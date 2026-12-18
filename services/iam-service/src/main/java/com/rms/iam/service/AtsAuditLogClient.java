package com.rms.iam.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Component
public class AtsAuditLogClient {
    private final RestTemplate rest;
    private final String atsUrl;
    private final String internalSecret;
    private final AuditNames names;

    public AtsAuditLogClient(RestTemplateBuilder builder,
            @Value("${rms.ats-service-url:http://localhost:8084}") String atsUrl,
            @Value("${rms.internal-secret}") String internalSecret, AuditNames names) {
        this.rest = builder.build();
        this.atsUrl = atsUrl;
        this.internalSecret = internalSecret;
        this.names = names;
    }

    public Page<AuditLogService.NamedLog<AtsAuditEntry>> search(UUID tenantId, UUID actorId, String entityId, String actionType,
            Instant from, Instant to, int page, int size, String tenantName, String actorName, String entityName) {
        var search = new AuditSearch(tenantId, actorId, entityId, actionType, from, to, page, size,
                names.tenantIds(tenantName), names.userIds(actorName), names.userIds(entityName));
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Internal-Secret", internalSecret);
        var result = rest.exchange(atsUrl + "/internal/admin/audit-logs/search", HttpMethod.POST,
                new HttpEntity<>(search, headers), AtsAuditPage.class).getBody();
        if (result == null) throw new IllegalStateException("ATS returned no audit page");
        var directory = names.directory(result.content().stream().map(AtsAuditEntry::tenantId),
                result.content().stream().flatMap(log -> Stream.of(log.actorId(), log.candidateId())), Stream.empty());
        var entries = result.content().stream().map(log -> new AuditLogService.NamedLog<>(log,
                directory.tenants().get(log.tenantId()), directory.userName(log.actorId()),
                directory.userName(log.candidateId()))).toList();
        return new PageImpl<>(entries, PageRequest.of(result.number(), result.size()), result.totalElements());
    }

    private record AuditSearch(UUID tenantId, UUID actorId, String entityId, String actionType, Instant from, Instant to,
                               int page, int size, List<UUID> tenantIds, List<UUID> actorIds, List<UUID> candidateIds) {}

    public record AtsAuditPage(List<AtsAuditEntry> content, int number, int size, long totalElements,
                               int totalPages, boolean first, boolean last) {}
    public record AtsAuditEntry(UUID id, UUID tenantId, UUID actorId, String actionType, String entityType,
                                UUID entityId, Object beforeState, Object afterState, String ipAddress,
                                String deviceInfo, Instant createdAt, UUID candidateId) {}
}
