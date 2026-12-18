package com.rms.iam.service;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.rms.iam.entity.AuditLog;
import com.rms.iam.repository.AuditLogRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

@Service
@Transactional(readOnly = true)
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;
    private final AuditNames names;

    public AuditLogService(AuditLogRepository auditLogRepository, AuditNames names) {
        this.auditLogRepository = auditLogRepository;
        this.names = names;
    }

    public Page<AuditLog> searchLogs(UUID tenantId, UUID actorId, String entityId, String actionType, Instant from, Instant to, Pageable pageable) {
        Specification<AuditLog> spec = buildSpecification(tenantId, actorId, entityId, actionType, from, to);
        return auditLogRepository.findAll(spec, pageable);
    }

    public Page<NamedLog<AuditLog>> searchNamedLogs(UUID tenantId, UUID actorId, String entityId, String actionType,
            Instant from, Instant to, Pageable pageable, String tenantName, String actorName, String entityName) {
        var tenantIds = names.tenantIds(tenantName);
        var actorIds = names.userIds(actorName);
        var spec = buildSpecification(tenantId, actorId, entityId, actionType, from, to);
        if (tenantIds != null) spec = spec.and((root, query, cb) ->
                tenantIds.isEmpty() ? cb.disjunction() : root.get("tenantId").in(tenantIds));
        if (actorIds != null) spec = spec.and((root, query, cb) ->
                actorIds.isEmpty() ? cb.disjunction() : root.get("actorId").in(actorIds));
        if (org.springframework.util.StringUtils.hasText(entityName)) {
            var users = names.registrationIds(entityName);
            var tenants = names.tenantIds(entityName);
            var invites = names.invitationIds(entityName);
            spec = spec.and((root, query, cb) -> {
                var matches = new ArrayList<Predicate>();
                if (!users.isEmpty()) matches.add(cb.and(cb.equal(root.get("entityType"), "USER"),
                        root.get("entityId").in(users.stream().map(UUID::toString).toList())));
                if (!tenants.isEmpty()) matches.add(cb.and(cb.equal(root.get("entityType"), "TENANT"),
                        root.get("entityId").in(tenants.stream().map(UUID::toString).toList())));
                if (!invites.isEmpty()) matches.add(cb.and(cb.equal(root.get("entityType"), "INVITATION"),
                        root.get("entityId").in(invites.stream().map(UUID::toString).toList())));
                for (String state : List.of("beforeState", "afterState")) {
                    for (String field : List.of("name", "fullName", "company", "email")) {
                        var value = cb.function("jsonb_extract_path_text", String.class, root.get(state), cb.literal(field));
                        matches.add(AuditNames.contains(cb, value, entityName));
                    }
                }
                return cb.or(matches.toArray(Predicate[]::new));
            });
        }

        var logs = auditLogRepository.findAll(spec, pageable);
        var directory = names.directory(Stream.concat(logs.stream().map(AuditLog::getTenantId), entityIds(logs, "TENANT")),
                Stream.concat(logs.stream().map(AuditLog::getActorId), entityIds(logs, "USER")), entityIds(logs, "INVITATION"));
        return logs.map(log -> {
            UUID id = AuditNames.parseId(log.getEntityId());
            var account = directory.accounts().get(id);
            String historical = AuditNames.first(names.historicalName(log.getAfterState()), names.historicalName(log.getBeforeState()));
            String objectName = switch (log.getEntityType()) {
                case "TENANT" -> AuditNames.first(directory.tenants().get(id), historical);
                case "USER" -> AuditNames.first(historical, account == null ? null
                        : AuditNames.first(account.pendingCompanyName(), account.name()));
                case "INVITATION" -> AuditNames.first(directory.invitations().get(id), historical);
                default -> historical;
            };
            return new NamedLog<>(log, directory.tenants().get(log.getTenantId()), directory.userName(log.getActorId()), objectName);
        });
    }

    private Stream<UUID> entityIds(Page<AuditLog> logs, String type) {
        return logs.stream().filter(log -> type.equals(log.getEntityType())).map(log -> AuditNames.parseId(log.getEntityId()));
    }

    public record NamedLog<T>(@JsonUnwrapped T log, String tenantName, String actorName, String entityName) {}

    private Specification<AuditLog> buildSpecification(UUID tenantId, UUID actorId, String entityId, String actionType, Instant from, Instant to) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (tenantId != null) predicates.add(cb.equal(root.get("tenantId"), tenantId));
            if (actorId != null) predicates.add(cb.equal(root.get("actorId"), actorId));
            if (entityId != null && !entityId.isBlank()) predicates.add(cb.equal(root.get("entityId"), entityId));
            if (actionType != null && !actionType.isBlank()) predicates.add(cb.equal(root.get("actionType"), actionType));
            if (from != null) predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            if (to != null) predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

}
