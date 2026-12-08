package com.rms.job.controller;

import com.rms.job.dto.response.JobInternalStatusResponse;
import com.rms.job.dto.response.JobSummaryResponse;
import com.rms.job.service.JobService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping
@RequiredArgsConstructor
@Tag(name = "Internal - Jobs")
public class InternalJobController {

    private final JobService jobService;

    @GetMapping({"/internal/jobs/matching-candidates", "/api/v1/internal/jobs/matching-candidates"})
    public List<MatchingJob> matchingCandidates() {
        return jobService.publishedJobsForMatching();
    }

    /** A published job plus the text the AI matching model scores it on. */
    public record MatchingJob(JobSummaryResponse job, String matchingText) {}

    @GetMapping({"/internal/jobs/{id}/matching-details", "/api/v1/internal/jobs/{id}/matching-details"})
    public MatchingDetails getMatchingDetails(@PathVariable Long id) {
        return jobService.getMatchingDetails(id);
    }

    public record MatchingDetails(Long id, java.util.UUID tenantId, String title, String description, String requirements,
            List<String> skills, String matchingText, String experienceLevel, String status) {}

    @GetMapping({"/internal/jobs/{id}/status", "/api/v1/internal/jobs/{id}/status", "/internal/jobs/{id}", "/api/v1/internal/jobs/{id}"})
    @Operation(summary = "Get current status of a job (used by ATS Service)")
    public JobInternalStatusResponse getStatus(@PathVariable Long id) {
        return jobService.getInternalStatus(id);
    }
}
