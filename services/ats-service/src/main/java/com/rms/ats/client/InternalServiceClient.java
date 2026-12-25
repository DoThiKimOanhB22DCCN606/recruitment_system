package com.rms.ats.client;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.rms.ats.config.RequestContext;

@Component
public class InternalServiceClient {

    private final RestClient restClient;
    private final String jobServiceUrl;
    private final String profileServiceUrl;
    private final String iamServiceUrl;
    private final String matchingServiceUrl;
    private final String internalSecret;
    private final boolean mock;

    public InternalServiceClient(
            RestClient.Builder builder,
            @Value("${app.internal.job-service-url:http://localhost:8083}") String jobServiceUrl,
            @Value("${app.internal.profile-service-url:http://localhost:8082}") String profileServiceUrl,
            @Value("${app.internal.iam-service-url:http://localhost:8081}") String iamServiceUrl,
            @Value("${app.internal.matching-service-url:http://localhost:8090}") String matchingServiceUrl,
            @Value("${app.internal.secret:${rms.internal-secret:${INTERNAL_SECRET:uuid-internal-secret-12345}}}") String internalSecret,
            @Value("${app.internal.mock:true}") boolean mock) {
        this.restClient = builder.build();
        this.jobServiceUrl = jobServiceUrl;
        this.profileServiceUrl = profileServiceUrl;
        this.iamServiceUrl = iamServiceUrl;
        this.matchingServiceUrl = matchingServiceUrl;
        this.internalSecret = internalSecret;
        this.mock = mock;
    }

    public java.util.List<UUID> getTenantRecruiterIds(UUID tenantId) {
        if (mock || tenantId == null) return java.util.List.of();
        try {
            UUID[] ids = restClient.get().uri(iamServiceUrl + "/internal/tenants/{tenantId}/recruiters", tenantId)
                    .header("X-Internal-Secret", internalSecret).retrieve().body(UUID[].class);
            return ids == null ? java.util.List.of() : java.util.List.of(ids);
        } catch (Exception e) { return java.util.List.of(); }
    }

    public UserIdentity getUserIdentity(UUID userId) {
        if (mock) return null;
        return restClient.get().uri(iamServiceUrl + "/internal/users/{userId}/identity", userId)
                .header("X-Internal-Secret", internalSecret).retrieve().body(UserIdentity.class);
    }

    @Cacheable(value = "job-status", key = "#jobId")
    public JobStatus getJobStatus(Long jobId) {
        if (mock) return new JobStatus(jobId,
                UUID.fromString("00000000-0000-4000-8000-000000000100"), "PUBLISHED",
                UUID.fromString("00000000-0000-4000-8000-000000000002"));
        return restClient.get().uri(jobServiceUrl + "/internal/jobs/{jobId}/status", jobId)
                .header("X-Internal-Secret", internalSecret).retrieve().body(JobStatus.class);
    }

    public JobStatus getJobStatus(UUID jobId) { return getJobStatus(jobId.getLeastSignificantBits()); }

    @Cacheable(value = "cv-details", key = "#cvId + ':' + #candidateId")
    public CvDetails getCv(Long cvId, UUID candidateId) {
        if (mock) return new CvDetails(cvId, candidateId, null, null, null, null, true, null);
        return restClient.get().uri(profileServiceUrl + "/internal/cvs/{cvId}", cvId)
                .header("X-Internal-Secret", internalSecret)
                .header("X-User-Id", (RequestContext.currentUserId() != null
                        ? RequestContext.currentUserId() : candidateId).toString())
                .retrieve().body(CvDetails.class);
    }

    public byte[] downloadCv(Long cvId) {
        if (mock) return new byte[0];
        return restClient.get().uri(profileServiceUrl + "/internal/cvs/{cvId}/file", cvId)
                .header("X-Internal-Secret", internalSecret).header("X-User-Id", RequestContext.userId().toString())
                .retrieve().body(byte[].class);
    }

    public CvDetails getCv(UUID cvId, UUID candidateId) { return getCv(cvId.getLeastSignificantBits(), candidateId); }

    public CvMatchingText getCvMatchingText(Long cvId, UUID candidateId) {
        if (mock) return new CvMatchingText("Candidate CV " + cvId, "READY");
        return restClient.get().uri(profileServiceUrl + "/internal/cvs/{cvId}/matching-text?candidateId={candidateId}",
                        cvId, candidateId)
                .header("X-Internal-Secret", internalSecret)
                .retrieve().body(CvMatchingText.class);
    }

    public record CvMatchingText(String text, String status) {}

    public JobDetails getJobDetails(Long jobId) {
        if (mock) return new JobDetails(jobId,
                UUID.fromString("00000000-0000-4000-8000-000000000100"), "Job " + jobId, "", "", java.util.List.of(),
                "Job " + jobId, null);
        return restClient.get().uri(jobServiceUrl + "/internal/jobs/{jobId}/matching-details", jobId)
                .header("X-Internal-Secret", internalSecret).retrieve().body(JobDetails.class);
    }

    public MatchResult match(String candidateText, String jobText) {
        if (mock) return new MatchResult(0.5, 12.5, 0, "Not Relevant");
        return restClient.post().uri(matchingServiceUrl + "/internal/match")
                .header("X-Internal-Secret", internalSecret).body(new MatchRequest(candidateText, jobText))
                .retrieve().body(MatchResult.class);
    }

    /**
     * What the AI model reads for the CV attached to an application: sections parsed from the PDF, skills and
     * years of experience. Null when the CV no longer exists (deleted after the application was closed).
     */
    public CvMatchingProfile getCvMatchingProfile(Long cvId) {
        if (mock) return new CvMatchingProfile(cvId, "OK", java.util.List.of(
                new ProfileSection("headline", "Headline", "Candidate CV " + cvId)), java.util.List.of(), 0);
        try {
            return restClient.get().uri(profileServiceUrl + "/internal/cvs/{cvId}/matching-profile", cvId)
                    .header("X-Internal-Secret", internalSecret).retrieve().body(CvMatchingProfile.class);
        } catch (org.springframework.web.client.HttpClientErrorException.NotFound e) {
            return null;
        }
    }

    /** Leave-one-out explanation of the candidate/job score from the AI matching service. */
    public ExplainResult explain(String jobText, java.util.List<ProfileSection> sections,
            java.util.List<ProfileSection> jobParts) {
        if (mock) return new ExplainResult(0.5, 12.5, 0, "Not Relevant", sections.stream()
                .map(section -> new SectionContribution(section.key(), section.label(), section.text(), 0, 0.5,
                        false, false, null))
                .toList());
        return restClient.post().uri(matchingServiceUrl + "/internal/explain")
                .header("X-Internal-Secret", internalSecret).body(new ExplainRequest(jobText, sections, jobParts))
                .retrieve().body(ExplainResult.class);
    }

    /** {@code matchingText} is built by Job Service and shared with candidate recommendations. */
    public record JobDetails(Long id, UUID tenantId, String title, String description, String requirements,
            java.util.List<String> skills, String matchingText, String experienceLevel) {}
    public record MatchRequest(String candidateText, String jobText) {}
    /** score = raw cosine; percentage/level/label = calibrated relevance from the AI service. */
    public record MatchResult(double score, double percentage, int level, String label) {}
    public record ProfileSection(String key, String label, String text) {}
    /**
     * status OK = scorable; UNREADABLE = the PDF holds no usable text (sections empty). {@code sections} are what
     * the model scores; {@code skillText} is the whole CV, for the rule-based skill check.
     */
    public record CvMatchingProfile(Long cvId, String status, java.util.List<ProfileSection> sections,
            java.util.List<String> skills, double experienceYears, String skillText) {
        public CvMatchingProfile(Long cvId, String status, java.util.List<ProfileSection> sections,
                java.util.List<String> skills, double experienceYears) {
            this(cvId, status, sections, skills, experienceYears, null);
        }

        /** Text searched for the job's skills: the whole CV, or the scored text if the whole CV is unknown. */
        public String skillMatchText() {
            return skillText != null && !skillText.isBlank() ? skillText : text();
        }

        public boolean scorable() {
            return "OK".equals(status) && sections != null && !sections.isEmpty();
        }

        /** The matching text: sections joined exactly as the AI service joins them for explanations. */
        public String text() {
            return String.join(". ", sections.stream().map(ProfileSection::text).toList());
        }
    }
    /** jobParts = raw job fields (title, skills, requirements, description) the AI service splits into pieces. */
    public record ExplainRequest(String jobText, java.util.List<ProfileSection> sections,
            java.util.List<ProfileSection> jobParts) {}
    /** Closest JD piece to a CV section; the nearest part of the job, not the cause of the score. */
    public record JdMatch(String key, String label, String text, double similarity, boolean truncated) {}
    /**
     * contribution = calibrated percentage points lost when the section is removed (may be negative);
     * jdMatch is null when no JD piece is similar enough.
     */
    public record SectionContribution(String key, String label, String text, double contribution, double similarity,
            boolean truncated, boolean partiallyRead, JdMatch jdMatch) {}
    public record ExplainResult(double score, double percentage, int level, String label,
            java.util.List<SectionContribution> sections) {}
    public record JobStatus(Long jobId, UUID tenantId, String status, UUID recruiterId, String title) {
        public JobStatus(Long jobId, UUID tenantId, String status, UUID recruiterId) {
            this(jobId, tenantId, status, recruiterId, null);
        }
    }
    public record UserIdentity(UUID userId, String email, String role, String fullName) {}
    public record CvDetails(Long cvId, UUID candidateId, String candidateName, String candidateEmail,
            String fileName, String downloadUrl, boolean valid, String contentType) {
        public CvDetails(Long cvId, UUID candidateId) { this(cvId, candidateId, null, null, null, null, true, null); }
    }
}
