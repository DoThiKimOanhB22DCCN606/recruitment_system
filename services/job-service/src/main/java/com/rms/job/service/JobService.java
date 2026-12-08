package com.rms.job.service;

import com.rms.job.dto.request.*;
import com.rms.job.dto.response.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface JobService {

    JobResponse createJob(JobCreateRequest request, UUID userId, UUID tenantId, String role);

    JobResponse updateJob(Long jobId, JobUpdateRequest request, UUID userId, UUID tenantId, String role);

    void deleteJob(Long jobId, UUID userId, UUID tenantId, String role);

    JobResponse getJobById(Long jobId, UUID tenantId, String role);

    Page<JobSummaryResponse> listJobs(UUID tenantId, String role, Long companyId, Pageable pageable);

    Page<JobSummaryResponse> search(JobSearchRequest request);

    JobResponse changeStatus(Long jobId, JobStatusChangeRequest request, UUID userId, UUID tenantId, String role);

    List<JobStatusHistoryResponse> getStatusHistory(Long jobId);

    JobInternalStatusResponse getInternalStatus(Long jobId);
    com.rms.job.controller.InternalJobController.MatchingDetails getMatchingDetails(Long jobId);
    java.util.List<com.rms.job.controller.InternalJobController.MatchingJob> publishedJobsForMatching();

    /** Invoked by scheduled task; closes every PUBLISHED job whose expiresAt has passed. */
    int closeExpiredJobs();
}
