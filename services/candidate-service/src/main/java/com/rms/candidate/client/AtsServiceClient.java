package com.rms.candidate.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
public class AtsServiceClient {

    private final RestTemplate restTemplate;
    private final String atsServiceUrl;
    private final String jobServiceUrl;
    private final String matchingServiceUrl;
    private final String internalSecret;

    public AtsServiceClient(RestTemplateBuilder builder,
            @Value("${app.internal.ats-service-url:http://localhost:8084}") String atsServiceUrl,
            @Value("${app.internal.job-service-url:http://localhost:8083}") String jobServiceUrl,
            @Value("${app.internal.matching-service-url:http://localhost:8090}") String matchingServiceUrl,
            @Value("${app.internal.secret:${rms.internal-secret:${INTERNAL_SECRET:uuid-internal-secret-12345}}}") String internalSecret) {
        this.restTemplate = builder.setConnectTimeout(Duration.ofSeconds(3)).setReadTimeout(Duration.ofSeconds(30)).build();
        this.atsServiceUrl = atsServiceUrl;
        this.jobServiceUrl = jobServiceUrl;
        this.matchingServiceUrl = matchingServiceUrl;
        this.internalSecret = internalSecret;
    }

    public boolean isCvInUse(Object cvId) {
        try {
            HttpHeaders headers = internalHeaders();
            var response = restTemplate.exchange(atsServiceUrl + "/internal/cvs/" + cvId + "/in-use",
                    HttpMethod.GET, new HttpEntity<>(headers), Boolean.class);
            return Boolean.TRUE.equals(response.getBody());
        } catch (Exception e) {
            log.warn("Could not reach ATS service to check CV status: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Numeric ids of jobs the candidate has applied to. If ATS is unreachable the recommendations are still
     * served, so this degrades to an empty list (applied jobs may then reappear) instead of failing the page.
     */
    public List<Long> appliedJobIds(UUID candidateId) {
        try {
            var response = restTemplate.exchange(atsServiceUrl + "/internal/candidates/" + candidateId + "/applied-job-ids",
                    HttpMethod.GET, new HttpEntity<>(internalHeaders()), Long[].class);
            return response.getBody() == null ? List.of() : List.of(response.getBody());
        } catch (Exception e) {
            log.warn("Could not reach ATS service to exclude applied jobs: {}", e.getMessage());
            return List.of();
        }
    }

    public List<MatchingJob> publishedJobs() {
        var response = restTemplate.exchange(jobServiceUrl + "/internal/jobs/matching-candidates",
                HttpMethod.GET, new HttpEntity<>(internalHeaders()), MatchingJob[].class);
        return response.getBody() == null ? List.of() : List.of(response.getBody());
    }

    public MatchResult match(String candidateText, String jobText) {
        var request = new MatchRequest(candidateText, jobText);
        var response = restTemplate.exchange(matchingServiceUrl + "/internal/match", HttpMethod.POST,
                new HttpEntity<>(request, internalHeaders()), MatchResult.class);
        return response.getBody();
    }

    /** Scores one candidate against many jobs in a single AI call (the candidate is encoded once). */
    public List<BatchResult> matchBatch(String candidateText, List<BatchJob> jobs) {
        var response = restTemplate.exchange(matchingServiceUrl + "/internal/match-batch", HttpMethod.POST,
                new HttpEntity<>(new MatchBatchRequest(candidateText, jobs), internalHeaders()), MatchBatchResponse.class);
        return response.getBody() == null || response.getBody().results() == null
                ? List.of() : response.getBody().results();
    }

    /** Job fields used to explain a match; job-service answers 404 for an unknown job (thrown to the caller). */
    public JobMatchingDetails jobMatchingDetails(Long jobId) {
        return restTemplate.exchange(jobServiceUrl + "/internal/jobs/" + jobId + "/matching-details",
                HttpMethod.GET, new HttpEntity<>(internalHeaders()), JobMatchingDetails.class).getBody();
    }

    /** Leave-one-out explanation of one candidate/job score (same model and calibration as matching). */
    public ExplainResult explain(String jobText, List<ExplainSection> sections, List<ExplainSection> jobParts) {
        return restTemplate.exchange(matchingServiceUrl + "/internal/explain", HttpMethod.POST,
                new HttpEntity<>(new ExplainRequest(jobText, sections, jobParts), internalHeaders()),
                ExplainResult.class).getBody();
    }

    /**
     * Parses a CV PDF into the sectioned text the matching model reads (AI service, POST /internal/cv/parse).
     * Throws when the AI service cannot be reached; an unreadable PDF is a normal result (status UNREADABLE).
     */
    public CvParseResult parseCv(byte[] pdf, String candidateName) {
        HttpHeaders headers = internalHeaders();
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_PDF);
        if (candidateName != null && !candidateName.isBlank()) {
            headers.set("X-Candidate-Name", java.net.URLEncoder.encode(candidateName, java.nio.charset.StandardCharsets.UTF_8)
                    .replace("+", "%20"));
        }
        return restTemplate.exchange(matchingServiceUrl + "/internal/cv/parse", HttpMethod.POST,
                new HttpEntity<>(pdf, headers), CvParseResult.class).getBody();
    }

    /** Version of the AI service's CV parser; stored parses from an older version are redone. */
    public int cvParserVersion() {
        var body = restTemplate.exchange(matchingServiceUrl + "/internal/cv/parser-info", HttpMethod.GET,
                new HttpEntity<>(internalHeaders()), ParserInfo.class).getBody();
        if (body == null) throw new IllegalStateException("Empty parser-info response");
        return body.parserVersion();
    }

    private HttpHeaders internalHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Internal-Secret", internalSecret);
        return headers;
    }

    public record CvParseResult(int parserVersion, String status, String reason,
            List<com.rms.candidate.entity.CvParsedContent.Section> sections, List<String> skills,
            List<com.rms.candidate.entity.CvParsedContent.Period> periods) {}
    public record ParserInfo(int parserVersion) {}
    public record MatchRequest(String candidateText, String jobText) {}
    public record BatchJob(String id, String text) {}
    public record MatchBatchRequest(String candidateText, List<BatchJob> jobs) {}
    public record BatchResult(String id, double score, double percentage, int level, String label) {}
    public record MatchBatchResponse(List<BatchResult> results) {}
    /** score = raw cosine; percentage/level/label = calibrated relevance from the AI service. */
    public record MatchResult(double score, double percentage, int level, String label) {}
    public record JobMatchingDetails(Long id, UUID tenantId, String title, String description, String requirements,
            List<String> skills, String matchingText, String experienceLevel, String status) {}
    public record ExplainSection(String key, String label, String text) {}
    public record ExplainRequest(String jobText, List<ExplainSection> sections, List<ExplainSection> jobParts) {}
    /** Closest JD piece to a profile section; the nearest part of the job, not the cause of the score. */
    public record JdMatch(String key, String label, String text, double similarity, boolean truncated) {}
    /** contribution = calibrated percentage points lost when the section is removed (may be negative). */
    public record SectionContribution(String key, String label, String text, double contribution, double similarity,
            boolean truncated, boolean partiallyRead, JdMatch jdMatch) {}
    public record ExplainResult(double score, double percentage, int level, String label,
            List<SectionContribution> sections) {}
    /** A published job plus the text Job Service builds for matching (shared with ATS ranking). */
    public record MatchingJob(JobSummary job, String matchingText) {}
    public record JobSummary(Long id, UUID tenantId, String title, String companyName, String location,
            java.math.BigDecimal salaryMin, java.math.BigDecimal salaryMax, String salaryCurrency,
            String employmentType, String workType, String status, List<String> skills,
            java.time.LocalDateTime publishedAt, java.time.LocalDateTime expiresAt) {}
}
