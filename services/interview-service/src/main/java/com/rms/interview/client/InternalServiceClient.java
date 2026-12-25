package com.rms.interview.client;

import java.util.UUID;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.rms.interview.config.RequestContext;

@Component
public class InternalServiceClient {

    private final RestClient restClient;
    private final String atsServiceUrl;
    private final String userServiceUrl;
    private final String jobServiceUrl;
    private final String internalSecret;
    private final boolean mockUsers;

    public InternalServiceClient(
            RestClient.Builder builder,
            @Value("${app.internal.ats-service-url}") String atsServiceUrl,
            @Value("${app.internal.user-service-url}") String userServiceUrl,
            @Value("${app.internal.job-service-url:http://localhost:8083}") String jobServiceUrl,
            @Value("${app.internal.secret:${rms.internal-secret:${INTERNAL_SECRET:uuid-internal-secret-12345}}}") String internalSecret,
            @Value("${app.internal.mock-users:true}") boolean mockUsers) {
        this.restClient = builder.build();
        this.atsServiceUrl = atsServiceUrl;
        this.userServiceUrl = userServiceUrl;
        this.jobServiceUrl = jobServiceUrl;
        this.internalSecret = internalSecret;
        this.mockUsers = mockUsers;
    }

    public ApplicationDetails getApplication(UUID applicationId) {
        return getApplication(applicationId, RequestContext.requireTenantId());
    }

    public ApplicationDetails getApplication(UUID applicationId, UUID tenantId) {
        return readApplication("/internal/applications/{id}", applicationId, tenantId, ApplicationDetails.class);
    }

    public ApplicationContext getApplicationContext(UUID applicationId) {
        return readApplication("/internal/applications/{id}/context", applicationId, RequestContext.requireTenantId(), ApplicationContext.class);
    }

    public JobDetails getJobDetails(Long jobId) {
        return restClient.get()
                .uri(jobServiceUrl + "/internal/jobs/{id}/status", jobId)
                .header("X-Internal-Secret", internalSecret)
                .retrieve()
                .body(JobDetails.class);
    }

    private <T> T readApplication(String path, UUID applicationId, UUID tenantId, Class<T> responseType) {
        return restClient.get()
                .uri(atsServiceUrl + path, applicationId)
                .header("X-Internal-Secret", internalSecret)
                .header("X-User-Id", RequestContext.userId().toString())
                .header("X-Tenant-Id", tenantId.toString())
                .header("X-User-Role", RequestContext.role())
                .retrieve()
                .body(responseType);
    }

    public List<UUID> getCandidateApplicationIds(UUID candidateId) {
        List<UUID> ids = restClient.get()
                .uri(atsServiceUrl + "/internal/candidates/{candidateId}/application-ids", candidateId)
                .header("X-Internal-Secret", internalSecret)
                .retrieve()
                .body(new org.springframework.core.ParameterizedTypeReference<List<UUID>>() {});
        return ids == null ? List.of() : ids;
    }

    @Cacheable(value = "users", key = "#userId + ':' + #tenantId")
    public UserDetails getUser(UUID userId, UUID tenantId) {
        if (mockUsers) {
            return new UserDetails(userId, tenantId, "RECRUITER");
        }
        return restClient.get()
                .uri(userServiceUrl + "/internal/tenants/{tenantId}/users/{userId}", tenantId, userId)
                .header("X-Internal-Secret", internalSecret)
                .retrieve()
                .body(UserDetails.class);
    }

    public UserDetails getUserByEmail(String email, UUID tenantId) {
        if (mockUsers) {
            return new UserDetails(UUID.randomUUID(), tenantId, "RECRUITER");
        }
        java.net.URI uri = org.springframework.web.util.UriComponentsBuilder
                .fromUriString(userServiceUrl)
                .path("/internal/tenants/{tenantId}/users/by-email")
                .queryParam("email", "{email}")
                .encode()
                .buildAndExpand(tenantId, email)
                .toUri();
        return restClient.get()
                .uri(uri)
                .header("X-Internal-Secret", internalSecret)
                .retrieve()
                .body(UserDetails.class);
    }

    public record ApplicationContext(UUID tenantId, UUID candidateId, String status) {
    }

    public record JobDetails(Long id, Long jobId, UUID tenantId, UUID recruiterId,
                             String title, String status, boolean acceptingApplications) {
    }

    public record ApplicationDetails(
            UUID id,
            UUID tenantId,
            Long jobId,
            UUID candidateId,
            Long cvId,
            String coverLetter,
            String status,
            UUID currentStageId,
            String currentStageName,
            String candidateName,
            String candidateEmail) {
        public ApplicationDetails(UUID id, UUID tenantId, Long jobId, UUID candidateId,
                                  Long cvId, String coverLetter, String status,
                                  UUID currentStageId, String currentStageName) {
            this(id, tenantId, jobId, candidateId, cvId, coverLetter, status,
                    currentStageId, currentStageName, null, null);
        }

        public ApplicationContext context() {
            return new ApplicationContext(tenantId, candidateId, status);
        }
    }

    public record UserDetails(UUID id, UUID tenantId, String role, String fullName, String email) {
        public UserDetails(UUID id, UUID tenantId, String role) {
            this(id, tenantId, role, null, null);
        }
    }
}
