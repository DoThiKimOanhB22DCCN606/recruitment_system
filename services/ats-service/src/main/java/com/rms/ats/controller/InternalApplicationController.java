package com.rms.ats.controller;

import java.util.UUID;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import java.time.Instant;
import com.rms.ats.entity.AuditLog;
import com.rms.ats.entity.Application;
import com.rms.ats.repository.ApplicationRepository;
import com.rms.ats.repository.AuditLogRepository;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.util.Map;
import java.util.stream.Collectors;

import com.rms.ats.dto.ApplicationDtos.ApplicationContext;
import com.rms.ats.dto.ApplicationDtos.ApplicationResponse;
import com.rms.ats.service.ApplicationService;

@RestController
@RequestMapping
public class InternalApplicationController {

    private final ApplicationService service;
    private final AuditLogRepository auditLogs;
    private final ApplicationRepository applications;

    public InternalApplicationController(ApplicationService service, AuditLogRepository auditLogs,
                                         ApplicationRepository applications) {
        this.service = service;
        this.auditLogs = auditLogs;
        this.applications = applications;
    }

    @GetMapping("/internal/admin/audit-logs")
    public Page<AuditLog> searchAuditLogs(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) String actionType,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return findAuditLogs(new AuditSearch(tenantId, actorId, entityId, actionType, from, to, page, size, null, null, null));
    }

    @PostMapping("/internal/admin/audit-logs/search")
    public Page<NamedAuditEntry> searchAuditLogs(@RequestBody AuditSearch search) {
        Page<AuditLog> logs = findAuditLogs(search);
        List<UUID> applicationIds = logs.stream().filter(log -> "APPLICATION".equals(log.getEntityType()))
                .map(AuditLog::getEntityId).filter(java.util.Objects::nonNull).distinct().toList();
        Map<UUID, UUID> candidates = applications.findAllById(applicationIds).stream()
                .filter(application -> application.getCandidateId() != null)
                .collect(Collectors.toMap(Application::getId, Application::getCandidateId));
        return logs.map(log -> new NamedAuditEntry(log,
                "APPLICATION".equals(log.getEntityType()) ? candidates.get(log.getEntityId()) : null));
    }

    private Page<AuditLog> findAuditLogs(AuditSearch search) {
        Specification<AuditLog> spec = (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (search.tenantId() != null) predicates.add(cb.equal(root.get("tenantId"), search.tenantId()));
            if (search.actorId() != null) predicates.add(cb.equal(root.get("actorId"), search.actorId()));
            if (search.tenantIds() != null) predicates.add(search.tenantIds().isEmpty()
                    ? cb.disjunction() : root.get("tenantId").in(search.tenantIds()));
            if (search.actorIds() != null) predicates.add(search.actorIds().isEmpty()
                    ? cb.disjunction() : root.get("actorId").in(search.actorIds()));
            if (search.candidateIds() != null) {
                if (search.candidateIds().isEmpty()) {
                    predicates.add(cb.disjunction());
                } else {
                    var subquery = query.subquery(UUID.class);
                    var application = subquery.from(Application.class);
                    subquery.select(application.get("id")).where(application.get("candidateId").in(search.candidateIds()));
                    predicates.add(cb.and(cb.equal(root.get("entityType"), "APPLICATION"), root.get("entityId").in(subquery)));
                }
            }
            if (search.entityId() != null && !search.entityId().isBlank()) {
                try {
                    predicates.add(cb.equal(root.get("entityId"), UUID.fromString(search.entityId())));
                } catch (IllegalArgumentException ignored) {
                    predicates.add(cb.disjunction());
                }
            }
            if (search.actionType() != null && !search.actionType().isBlank()) predicates.add(cb.equal(root.get("actionType"), search.actionType()));
            if (search.from() != null) predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), search.from()));
            if (search.to() != null) predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), search.to()));
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        return auditLogs.findAll(spec, PageRequest.of(Math.max(0, search.page()), Math.min(Math.max(1, search.size()), 100),
                Sort.by(Sort.Direction.DESC, "createdAt", "id")));
    }

    public record AuditSearch(UUID tenantId, UUID actorId, String entityId, String actionType, Instant from, Instant to,
                              int page, int size, List<UUID> tenantIds, List<UUID> actorIds, List<UUID> candidateIds) {}

    public record NamedAuditEntry(@JsonUnwrapped AuditLog log, UUID candidateId) {}

    @GetMapping({"/internal/applications/{id}", "/api/v1/internal/applications/{id}"})
    public ApplicationResponse get(@PathVariable UUID id) {
        return service.getInternal(id);
    }

    @GetMapping("/internal/applications/{id}/context")
    public ApplicationContext getContext(@PathVariable UUID id) {
        return service.getInternalContext(id);
    }

    @GetMapping({"/internal/candidates/{candidateId}/application-ids", "/api/v1/internal/candidates/{candidateId}/application-ids"})
    public List<UUID> candidateApplicationIds(@PathVariable UUID candidateId) {
        return service.candidateApplicationIds(candidateId);
    }

    @GetMapping({"/internal/candidates/{candidateId}/applied-job-ids", "/api/v1/internal/candidates/{candidateId}/applied-job-ids"})
    public List<Long> candidateAppliedJobIds(@PathVariable UUID candidateId) {
        return service.candidateAppliedJobIds(candidateId);
    }

    @PostMapping({"/internal/applications/{id}/hire", "/api/v1/internal/applications/{id}/hire"})
    public ResponseEntity<Void> hire(
            @PathVariable UUID id,
            @RequestHeader(value = "X-Tenant-Id", required = false) UUID tenantIdHeader,
            @RequestParam(value = "tenantId", required = false) UUID tenantIdParam,
            @RequestHeader(value = "X-User-Id", required = false) UUID actorIdHeader,
            @RequestParam(value = "actorId", required = false) UUID actorIdParam) {
        UUID tenantId = tenantIdHeader != null ? tenantIdHeader : tenantIdParam;
        UUID actorId = actorIdHeader != null ? actorIdHeader : actorIdParam;
        service.hireInternal(id, tenantId, actorId);
        return ResponseEntity.ok().build();
    }

    @GetMapping({"/internal/applications/{id}/validate", "/api/v1/internal/applications/{id}/validate"})
    public ResponseEntity<Boolean> validate(
            @PathVariable UUID id,
            @RequestHeader(value = "X-Tenant-Id", required = false) UUID tenantIdHeader,
            @RequestParam(value = "tenantId", required = false) UUID tenantIdParam) {
        UUID tenantId = tenantIdHeader != null ? tenantIdHeader : tenantIdParam;
        return ResponseEntity.ok(service.validateInternal(id, tenantId));
    }

    @GetMapping({"/internal/cvs/{cvId}/in-use", "/api/v1/internal/cvs/{cvId}/in-use"})
    public ResponseEntity<Boolean> isCvInUse(@PathVariable Long cvId) {
        return ResponseEntity.ok(service.isCvInUse(cvId));
    }

    @PostMapping({"/internal/jobs/{jobId}/stages/default", "/api/v1/internal/jobs/{jobId}/stages/default"})
    public ResponseEntity<Void> createDefaultStages(
            @PathVariable String jobId,
            @RequestHeader(value = "X-Tenant-Id", required = false) UUID tenantIdHeader,
            @RequestParam(value = "tenantId", required = false) UUID tenantIdParam) {
        UUID tenantId = tenantIdHeader != null ? tenantIdHeader : tenantIdParam;
        service.createDefaultStagesForJob(jobId, tenantId);
        return ResponseEntity.ok().build();
    }
}

