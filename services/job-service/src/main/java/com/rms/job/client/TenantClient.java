package com.rms.job.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.UUID;

@Component
public class TenantClient {

    private final RestTemplate restTemplate;
    private final String iamServiceUrl;
    private final String internalSecret;

    public TenantClient(RestTemplateBuilder builder,
                         @Value("${app.internal.iam-service-url:${IAM_SERVICE_URL:http://localhost:8081}}") String iamServiceUrl,
                         @Value("${app.internal.secret:${rms.internal-secret:${INTERNAL_SECRET:uuid-internal-secret-12345}}}") String internalSecret) {
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(5))
                .build();
        this.iamServiceUrl = iamServiceUrl;
        this.internalSecret = internalSecret;
    }

    public String getName(UUID tenantId) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Internal-Secret", internalSecret);
        TenantName tenant = restTemplate.exchange(iamServiceUrl + "/internal/tenants/{id}",
                HttpMethod.GET, new HttpEntity<>(headers), TenantName.class, tenantId).getBody();
        if (tenant == null || tenant.name() == null || tenant.name().isBlank()) {
            throw new IllegalStateException("Tenant name is unavailable for tenant " + tenantId);
        }
        return tenant.name();
    }

    public record TenantName(String name) {}
}
