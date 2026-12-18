package com.rms.candidate.service.impl;

import com.rms.candidate.dto.request.CandidateProfileUpdateRequest;
import com.rms.candidate.dto.request.OpenToWorkRequest;
import com.rms.candidate.dto.response.CandidateCvResponse;
import com.rms.candidate.dto.response.CandidateProfileResponse;
import com.rms.candidate.dto.response.InternalCvResponse;
import com.rms.candidate.client.AtsServiceClient;
import com.rms.candidate.entity.*;
import com.rms.candidate.exception.ResourceNotFoundException;
import com.rms.candidate.minio.MinioStorageService;
import com.rms.candidate.repository.CandidateCvRepository;
import com.rms.candidate.repository.CandidateRepository;
import com.rms.candidate.service.CandidateMapper;
import com.rms.candidate.service.CandidateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CandidateServiceImpl implements CandidateService {

    private final CandidateRepository candidateRepository;
    private final CandidateCvRepository cvRepository;
    private final com.rms.candidate.repository.SkillRepository skillRepository;
    private final MinioStorageService minioStorageService;
    private final CandidateMapper mapper;
    private final com.rms.candidate.client.AtsServiceClient atsServiceClient;
    private final com.rms.candidate.client.IamServiceClient iamServiceClient;
    private final com.rms.candidate.messaging.NotificationPublisher notificationPublisher;

    @Override
    public CandidateProfileResponse getProfile(UUID userUuid) {
        return mapper.toResponse(getOrCreateCandidate(userUuid));
    }

    @Override
    public CandidateProfileResponse getProfile(Long userId) {
        return mapper.toResponse(getOrCreateCandidate(userId));
    }

    @Override
    public CandidateProfileResponse uploadAvatar(UUID userUuid, MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() > 2_097_152) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Avatar must be at most 2 MB");
        }
        String type;
        try (var is = file.getInputStream()) {
            byte[] header = is.readNBytes(12);
            boolean png = header.length >= 8 && (header[0] & 0xff) == 0x89
                    && header[1] == 'P' && header[2] == 'N' && header[3] == 'G'
                    && (header[4] & 0xff) == 13 && header[5] == 10
                    && (header[6] & 0xff) == 26 && header[7] == 10;
            boolean jpeg = header.length >= 3 && (header[0] & 0xff) == 0xff
                    && (header[1] & 0xff) == 0xd8 && (header[2] & 0xff) == 0xff;
            type = png ? "image/png" : jpeg ? "image/jpeg" : null;
        } catch (java.io.IOException e) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Cannot read avatar", e);
        }
        if (type == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Only PNG and JPEG avatars are supported");
        }
        Candidate candidate = getOrCreateCandidate(userUuid);
        String previous = candidate.getAvatarUrl();
        String key = minioStorageService.uploadAvatar(candidate.getId(), file, type);
        candidate.setAvatarUrl(key);
        try {
            CandidateProfileResponse response = mapper.toResponse(candidateRepository.saveAndFlush(candidate));
            if (previous != null && !previous.isBlank()) minioStorageService.deleteAvatar(previous);
            return response;
        } catch (RuntimeException e) {
            minioStorageService.deleteAvatar(key);
            throw e;
        }
    }

    @Override
    public byte[] getAvatar(UUID userUuid) {
        Candidate candidate = getOrCreateCandidate(userUuid);
        if (candidate.getAvatarUrl() == null || candidate.getAvatarUrl().isBlank()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND, "Avatar not found");
        }
        return minioStorageService.downloadAvatar(candidate.getAvatarUrl());
    }

    @Override
    public CandidateProfileResponse deleteAvatar(UUID userUuid) {
        Candidate candidate = getOrCreateCandidate(userUuid);
        String previous = candidate.getAvatarUrl();
        if (previous == null || previous.isBlank()) return mapper.toResponse(candidate);
        candidate.setAvatarUrl(null);
        CandidateProfileResponse response = mapper.toResponse(candidateRepository.saveAndFlush(candidate));
        minioStorageService.deleteAvatar(previous);
        return response;
    }

    @Override
    public CandidateProfileResponse updateProfile(UUID userUuid, CandidateProfileUpdateRequest request) {
        Candidate candidate = getOrCreateCandidate(userUuid);
        return updateProfileInternal(candidate, request);
    }

    @Override
    public CandidateProfileResponse updateProfile(Long userId, CandidateProfileUpdateRequest request) {
        Candidate candidate = getOrCreateCandidate(userId);
        return updateProfileInternal(candidate, request);
    }

    private CandidateProfileResponse updateProfileInternal(Candidate candidate, CandidateProfileUpdateRequest request) {
        candidate.setFullName(request.getFullName());
        candidate.setEmail(request.getEmail());
        candidate.setPhone(request.getPhone());
        candidate.setDateOfBirth(request.getDateOfBirth());
        candidate.setGender(request.getGender());
        candidate.setAddress(request.getAddress());
        candidate.setHeadline(request.getHeadline());
        candidate.setSummary(request.getSummary());

        replaceEducations(candidate, request.getEducations());
        replaceExperiences(candidate, request.getExperiences());
        replaceSkills(candidate, request.getSkills());
        replaceCertificates(candidate, request.getCertificates());
        replaceLanguages(candidate, request.getLanguages());
        replacePortfolioLinks(candidate, request.getPortfolioLinks());

        return mapper.toResponse(candidateRepository.save(candidate));
    }

    @Override
    public CandidateProfileResponse setOpenToWork(UUID userUuid, OpenToWorkRequest request) {
        Candidate candidate = getOrCreateCandidate(userUuid);
        return setOpenToWorkInternal(candidate, request);
    }

    @Override
    public CandidateProfileResponse setOpenToWork(Long userId, OpenToWorkRequest request) {
        Candidate candidate = getOrCreateCandidate(userId);
        return setOpenToWorkInternal(candidate, request);
    }

    private CandidateProfileResponse setOpenToWorkInternal(Candidate candidate, OpenToWorkRequest request) {
        candidate.setOpenToWork(Boolean.TRUE.equals(request.getOpenToWork()));
        candidate.setWarningSentAt(null);

        if (candidate.isOpenToWork()) {
            int days = request.getDurationDays() != null ? request.getDurationDays() : 30;
            candidate.setOpenToWorkUntil(LocalDateTime.now().plusDays(days));
        } else {
            candidate.setOpenToWorkUntil(null);
        }

        return mapper.toResponse(candidateRepository.save(candidate));
    }

    @Override
    public List<CandidateCvResponse> listCvs(UUID userUuid) {
        Candidate candidate = getOrCreateCandidate(userUuid);
        return listCvsInternal(candidate);
    }

    @Override
    public List<CandidateCvResponse> listCvs(Long userId) {
        Candidate candidate = getOrCreateCandidate(userId);
        return listCvsInternal(candidate);
    }

    private List<CandidateCvResponse> listCvsInternal(Candidate candidate) {
        return cvRepository.findByCandidateId(candidate.getId()).stream()
                .map(this::toCvResponse)
                .toList();
    }

    @Override
    public CandidateCvResponse uploadCv(UUID userUuid, MultipartFile file, boolean setAsDefault) {
        Candidate candidate = getOrCreateCandidate(userUuid);
        return uploadCvInternal(candidate, file, setAsDefault);
    }

    @Override
    public CandidateCvResponse uploadCv(Long userId, MultipartFile file, boolean setAsDefault) {
        Candidate candidate = getOrCreateCandidate(userId);
        return uploadCvInternal(candidate, file, setAsDefault);
    }

    private CandidateCvResponse uploadCvInternal(Candidate candidate, MultipartFile file, boolean setAsDefault) {
        if (file == null || file.isEmpty() || file.getSize() > 5_242_880) {
            throw new com.rms.common.exception.RmsException(
                    com.rms.common.exception.ErrorCode.ERR_FILE_TOO_LARGE,
                    "Tệp CV vượt quá 5 MB. Vui lòng chọn tệp khác.");
        }

        try (var is = file.getInputStream()) {
            byte[] header = new byte[4];
            int read = is.read(header);
            if (read < 4 || header[0] != 0x25 || header[1] != 0x50 || header[2] != 0x44 || header[3] != 0x46) {
                throw new com.rms.common.exception.RmsException(
                        com.rms.common.exception.ErrorCode.ERR_INVALID_FILE_TYPE,
                        "Tệp PDF không hợp lệ. Vui lòng chọn tệp PDF khác.");
            }
        } catch (com.rms.common.exception.RmsException e) {
            throw e;
        } catch (Exception e) {
            throw new com.rms.common.exception.RmsException(
                    com.rms.common.exception.ErrorCode.ERR_INVALID_FILE_TYPE,
                    "Could not read uploaded file content");
        }

        long currentCount = cvRepository.countByCandidateId(candidate.getId());
        if (currentCount >= 3) {
            throw new com.rms.common.exception.RmsException(
                    com.rms.common.exception.ErrorCode.ERR_CV_LIMIT_EXCEEDED,
                    "Maximum limit of 3 CVs reached");
        }

        // saveAndFlush: the new CV is inserted immediately (IDENTITY id), so the old default must be
        // cleared in the database first or the insert violates uq_candidate_default_cv.
        if (setAsDefault) {
            cvRepository.findByCandidateIdAndIsDefaultTrue(candidate.getId())
                    .ifPresent(existing -> { existing.setDefault(false); cvRepository.saveAndFlush(existing); });
        }

        String objectKey = minioStorageService.uploadCv(candidate.getId(), file);

        boolean isDefault = setAsDefault || currentCount == 0;
        CandidateCv cv = CandidateCv.builder()
                .candidate(candidate)
                .fileName(file.getOriginalFilename())
                .objectKey(objectKey)
                .fileSize(file.getSize())
                .contentType(file.getContentType())
                .isDefault(isDefault)
                .build();

        return toCvResponse(cvRepository.save(cv));
    }

    @Override
    public void deleteCv(UUID userUuid, Long cvId) {
        Candidate candidate = getOrCreateCandidate(userUuid);
        deleteCvInternal(candidate, cvId);
    }

    @Override
    public void deleteCv(Long userId, Long cvId) {
        Candidate candidate = getOrCreateCandidate(userId);
        deleteCvInternal(candidate, cvId);
    }

    private void deleteCvInternal(Candidate candidate, Long cvId) {
        CandidateCv cv = cvRepository.findById(cvId)
                .orElseThrow(() -> new ResourceNotFoundException("CV not found: " + cvId));
        ensureOwnership(candidate, cv);

        try {
            boolean inUse = atsServiceClient.isCvInUse(cvId);
            if (inUse) {
                throw new com.rms.common.exception.RmsException(
                        com.rms.common.exception.ErrorCode.ERR_CV_IN_USE,
                        "Cannot delete CV: currently attached to active job applications");
            }
        } catch (com.rms.common.exception.RmsException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Unable to verify CV usage with ATS service (failing closed): {}", e.getMessage());
            throw new com.rms.common.exception.RmsException(
                    com.rms.common.exception.ErrorCode.ERR_SERVICE_UNAVAILABLE,
                    "Unable to verify if CV is in use by ATS service. Deletion rejected for safety.");
        }

        minioStorageService.deleteObject(cv.getObjectKey());
        cvRepository.delete(cv);
        // Flush now: Hibernate runs updates before deletes, so promoting the next default CV
        // would otherwise hit uq_candidate_default_cv while the deleted row still exists.
        cvRepository.flush();

        if (cv.isDefault()) {
            List<CandidateCv> remaining = cvRepository.findByCandidateId(candidate.getId());
            if (!remaining.isEmpty()) {
                CandidateCv nextDefault = remaining.get(0);
                nextDefault.setDefault(true);
                cvRepository.save(nextDefault);
            }
        }
    }

    @Override
    public CandidateCvResponse setDefaultCv(UUID userUuid, Long cvId) {
        Candidate candidate = getOrCreateCandidate(userUuid);
        return setDefaultCvInternal(candidate, cvId);
    }

    @Override
    public CandidateCvResponse setDefaultCv(Long userId, Long cvId) {
        Candidate candidate = getOrCreateCandidate(userId);
        return setDefaultCvInternal(candidate, cvId);
    }

    private CandidateCvResponse setDefaultCvInternal(Candidate candidate, Long cvId) {
        CandidateCv target = cvRepository.findById(cvId)
                .orElseThrow(() -> new ResourceNotFoundException("CV not found: " + cvId));
        ensureOwnership(candidate, target);

        cvRepository.findByCandidateIdAndIsDefaultTrue(candidate.getId())
                .ifPresent(existing -> { existing.setDefault(false); cvRepository.saveAndFlush(existing); });

        target.setDefault(true);
        return toCvResponse(cvRepository.save(target));
    }

    @Override
    @Transactional(readOnly = true)
    /**
     * Builds the candidate text sent to the AI matching model (used by both ATS ranking and job
     * recommendations). The model reads only its first 128 tokens, so the short, high-signal fields
     * come first and long free text last: headline, skills, job titles, degrees, summary,
     * experience descriptions, education descriptions.
     */
    public String getMatchingText(UUID userUuid) {
        return String.join(". ", matchingSections(getProfile(userUuid)).stream()
                .map(com.rms.candidate.dto.response.MatchingProfileResponse.Section::text)
                .toList());
    }

    @Override
    public com.rms.candidate.dto.response.MatchingProfileResponse getMatchingProfile(UUID userUuid) {
        CandidateProfileResponse profile = getProfile(userUuid);
        List<String> skills = skillNames(profile);
        var experiences = profile.getExperiences() == null ? List.<CandidateProfileResponse.ExperienceDto>of()
                : profile.getExperiences();
        return new com.rms.candidate.dto.response.MatchingProfileResponse(
                matchingSections(profile), skills, experienceYears(experiences, LocalDate.now()));
    }

    /**
     * The profile split into the sections the AI model reads, ordered short and high-signal first because
     * the model only reads its first 128 tokens. Joining the texts with ". " gives the matching text.
     */
    private static List<com.rms.candidate.dto.response.MatchingProfileResponse.Section> matchingSections(
            CandidateProfileResponse profile) {
        var experiences = profile.getExperiences() == null ? List.<CandidateProfileResponse.ExperienceDto>of()
                : profile.getExperiences();
        var educations = profile.getEducations() == null ? List.<CandidateProfileResponse.EducationDto>of()
                : profile.getEducations();
        List<com.rms.candidate.dto.response.MatchingProfileResponse.Section> sections = new java.util.ArrayList<>();
        addSection(sections, "headline", "Tiêu đề hồ sơ", List.of(nullToEmpty(profile.getHeadline())));
        addSection(sections, "skills", "Kỹ năng", List.of(String.join(", ", skillNames(profile))));
        addSection(sections, "experienceTitles", "Vị trí đã làm", experiences.stream()
                .map(experience -> joinNonBlank(" - ", experience.getJobTitle(), experience.getCompanyName())).toList());
        addSection(sections, "education", "Học vấn", educations.stream()
                .map(education -> joinNonBlank(" ", education.getDegree(), education.getFieldOfStudy())).toList());
        addSection(sections, "summary", "Giới thiệu bản thân", List.of(nullToEmpty(profile.getSummary())));
        addSection(sections, "experienceDetails", "Mô tả kinh nghiệm", experiences.stream()
                .map(experience -> nullToEmpty(experience.getDescription())).toList());
        addSection(sections, "educationDetails", "Mô tả học vấn", educations.stream()
                .map(education -> nullToEmpty(education.getDescription())).toList());
        return sections;
    }

    private static void addSection(List<com.rms.candidate.dto.response.MatchingProfileResponse.Section> sections,
            String key, String label, List<String> values) {
        List<String> parts = new java.util.ArrayList<>();
        values.forEach(value -> addPart(parts, value));
        if (!parts.isEmpty()) {
            sections.add(new com.rms.candidate.dto.response.MatchingProfileResponse.Section(key, label, String.join(". ", parts)));
        }
    }

    private static List<String> skillNames(CandidateProfileResponse profile) {
        return profile.getSkills() == null ? List.of() : profile.getSkills().stream()
                .map(CandidateProfileResponse.SkillDto::getSkillName)
                .filter(name -> name != null && !name.isBlank())
                .map(String::trim)
                .toList();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /** Total years worked, merging overlapping periods; a current or open-ended job runs until {@code today}. */
    public static double experienceYears(List<CandidateProfileResponse.ExperienceDto> experiences, LocalDate today) {
        List<LocalDate[]> periods = experiences.stream()
                .filter(experience -> experience.getStartDate() != null && !experience.getStartDate().isAfter(today))
                .map(experience -> {
                    LocalDate end = experience.isCurrent() || experience.getEndDate() == null
                            || experience.getEndDate().isAfter(today) ? today : experience.getEndDate();
                    return new LocalDate[] {experience.getStartDate(), end};
                })
                .filter(period -> !period[1].isBefore(period[0]))
                .sorted(java.util.Comparator.comparing((LocalDate[] period) -> period[0]))
                .toList();
        long days = 0;
        LocalDate start = null;
        LocalDate end = null;
        for (LocalDate[] period : periods) {
            if (end != null && !period[0].isAfter(end)) {
                if (period[1].isAfter(end)) end = period[1];
                continue;
            }
            if (start != null) days += java.time.temporal.ChronoUnit.DAYS.between(start, end);
            start = period[0];
            end = period[1];
        }
        if (start != null) days += java.time.temporal.ChronoUnit.DAYS.between(start, end);
        return Math.round(days / 365.25 * 10) / 10.0;
    }

    private static void addPart(List<String> parts, String value) {
        if (value == null) return;
        // Collapse whitespace and trailing punctuation (parts are joined with ". ").
        String clean = value.replaceAll("\\s+", " ").trim().replaceAll("[\\s.;,:]+$", "");
        if (!clean.isEmpty()) parts.add(clean);
    }

    private static String joinNonBlank(String separator, String... values) {
        return String.join(separator, java.util.Arrays.stream(values)
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .toList());
    }

    /** Lowest relevance level shown as a recommendation: 1 = "Low Relevance"; "Not Relevant" jobs are hidden. */
    static final int MIN_RECOMMENDATION_LEVEL = 1;
    static final int MAX_RECOMMENDATIONS = 20;
    /** Jobs scored per AI call; matches the AI service's per-request limit with headroom. */
    public static final int MATCH_BATCH_SIZE = 200;

    /**
     * Published, unexpired jobs the candidate has not applied to, scored by the AI matching model against the
     * candidate profile and ranked by score. A single failed scoring call skips that job; if the job list or
     * every scoring call fails, the request fails with 503 rather than showing a silently incomplete list.
     */
    public List<JobRecommendation> recommendations(UUID userUuid) {
        String candidateText = getMatchingText(userUuid);
        if (candidateText.isBlank()) return List.of();

        List<AtsServiceClient.MatchingJob> jobs;
        try {
            jobs = atsServiceClient.publishedJobs();
        } catch (Exception e) {
            log.error("Could not load published jobs for recommendations: {}", e.getMessage());
            throw new com.rms.common.exception.RmsException(com.rms.common.exception.ErrorCode.ERR_SERVICE_UNAVAILABLE,
                    "Job recommendations are temporarily unavailable", e);
        }
        java.util.Set<Long> applied = new java.util.HashSet<>(atsServiceClient.appliedJobIds(userUuid));
        LocalDateTime now = LocalDateTime.now();
        List<AtsServiceClient.MatchingJob> candidates = jobs.stream()
                .filter(item -> item.job() != null && item.job().id() != null)
                .filter(item -> item.matchingText() != null && !item.matchingText().isBlank())
                .filter(item -> !applied.contains(item.job().id()))
                .filter(item -> item.job().expiresAt() == null || item.job().expiresAt().isAfter(now))
                .toList();

        // Scored in batches: one AI call per MATCH_BATCH_SIZE jobs instead of one per job. A failed batch is
        // skipped (logged) so a partial outage still returns the jobs that could be scored.
        List<JobRecommendation> scored = new java.util.ArrayList<>();
        int failures = 0;
        for (int start = 0; start < candidates.size(); start += MATCH_BATCH_SIZE) {
            var chunk = candidates.subList(start, Math.min(start + MATCH_BATCH_SIZE, candidates.size()));
            java.util.Map<String, AtsServiceClient.JobSummary> byId = new java.util.HashMap<>();
            chunk.forEach(item -> byId.put(String.valueOf(item.job().id()), item.job()));
            try {
                var results = atsServiceClient.matchBatch(candidateText, chunk.stream()
                        .map(item -> new AtsServiceClient.BatchJob(String.valueOf(item.job().id()), item.matchingText()))
                        .toList());
                for (var result : results) {
                    var job = byId.get(result.id());
                    if (job != null) {
                        scored.add(new JobRecommendation(job, result.score(), result.percentage(), result.level(), result.label()));
                    }
                }
            } catch (Exception e) {
                failures++;
                log.warn("Skipping {} jobs in recommendations: batch matching failed: {}", chunk.size(), e.getMessage());
            }
        }
        if (failures > 0 && scored.isEmpty()) {
            throw new com.rms.common.exception.RmsException(com.rms.common.exception.ErrorCode.ERR_SERVICE_UNAVAILABLE,
                    "Job recommendations are temporarily unavailable");
        }
        return scored.stream()
                .filter(recommendation -> recommendation.level() >= MIN_RECOMMENDATION_LEVEL)
                .sorted(java.util.Comparator.comparingDouble(JobRecommendation::score).reversed())
                .limit(MAX_RECOMMENDATIONS)
                .toList();
    }

    public record JobRecommendation(AtsServiceClient.JobSummary job, double score, double percentage,
            int level, String label) {}

    /**
     * Why a job is recommended to this candidate: the model's per-section contributions (same score as the
     * recommendation list), the closest JD piece per section, plus rule-based skill gaps and seniority fit.
     * Only published jobs can be explained; anything else is reported as not found.
     */
    public RecommendationExplanation explainRecommendation(UUID userUuid, Long jobId) {
        CandidateProfileResponse profile = getProfile(userUuid);
        var sections = matchingSections(profile);
        if (sections.isEmpty()) {
            throw new com.rms.common.exception.RmsException(com.rms.common.exception.ErrorCode.ERR_VALIDATION_FAILED,
                    "Complete your profile to see why jobs are recommended");
        }
        AtsServiceClient.JobMatchingDetails job;
        try {
            job = atsServiceClient.jobMatchingDetails(jobId);
        } catch (org.springframework.web.client.HttpClientErrorException.NotFound e) {
            job = null;
        } catch (Exception e) {
            log.error("Could not load job {} for a recommendation explanation: {}", jobId, e.getMessage());
            throw new com.rms.common.exception.RmsException(com.rms.common.exception.ErrorCode.ERR_SERVICE_UNAVAILABLE,
                    "The explanation is temporarily unavailable", e);
        }
        if (job == null || !"PUBLISHED".equals(job.status())) {
            throw new com.rms.common.exception.RmsException(com.rms.common.exception.ErrorCode.ERR_RESOURCE_NOT_FOUND,
                    "Job was not found");
        }
        AtsServiceClient.ExplainResult explained;
        try {
            explained = atsServiceClient.explain(jobMatchingText(job),
                    sections.stream().map(section -> new AtsServiceClient.ExplainSection(
                            section.key(), section.label(), section.text())).toList(),
                    jobParts(job));
        } catch (Exception e) {
            log.error("AI explanation failed for job {}: {}", jobId, e.getMessage());
            throw new com.rms.common.exception.RmsException(com.rms.common.exception.ErrorCode.ERR_SERVICE_UNAVAILABLE,
                    "The explanation is temporarily unavailable", e);
        }
        var experiences = profile.getExperiences() == null ? List.<CandidateProfileResponse.ExperienceDto>of()
                : profile.getExperiences();
        return new RecommendationExplanation(jobId, explained.score(), explained.percentage(), explained.level(),
                explained.label(), explained.sections(),
                com.rms.common.matching.MatchExplanationRules.skillOverlap(job.skills(), skillNames(profile)),
                com.rms.common.matching.MatchExplanationRules.seniorityFit(job.experienceLevel(),
                        experienceYears(experiences, LocalDate.now())));
    }

    public record RecommendationExplanation(Long jobId, double score, double percentage, int level, String label,
            List<AtsServiceClient.SectionContribution> sections,
            com.rms.common.matching.MatchExplanationRules.SkillOverlap skills,
            com.rms.common.matching.MatchExplanationRules.SeniorityFit seniority) {}

    /** Job fields in matching-text order (title, skills, requirements, description) for the closest-JD lookup. */
    private static List<AtsServiceClient.ExplainSection> jobParts(AtsServiceClient.JobMatchingDetails job) {
        List<AtsServiceClient.ExplainSection> parts = new java.util.ArrayList<>();
        addJobPart(parts, "title", "Chức danh", job.title());
        addJobPart(parts, "skills", "Kỹ năng yêu cầu", job.skills() == null ? null : String.join(", ", job.skills()));
        addJobPart(parts, "requirements", "Yêu cầu", job.requirements());
        addJobPart(parts, "description", "Mô tả công việc", job.description());
        return parts;
    }

    private static void addJobPart(List<AtsServiceClient.ExplainSection> parts, String key, String label, String text) {
        if (text != null && !text.isBlank()) parts.add(new AtsServiceClient.ExplainSection(key, label, text));
    }

    private static String jobMatchingText(AtsServiceClient.JobMatchingDetails job) {
        if (job.matchingText() != null && !job.matchingText().isBlank()) return job.matchingText();
        return String.join(". ", jobParts(job).stream().map(AtsServiceClient.ExplainSection::text).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public InternalCvResponse getCvForInternalVerification(Long cvId) {
        return cvRepository.findById(cvId)
                .map(cv -> InternalCvResponse.builder()
                        .cvId(cv.getId())
                        .candidateId(cv.getCandidate().getUserUuid())
                        .candidateName(cv.getCandidate().getFullName())
                        .candidateEmail(cv.getCandidate().getEmail())
                        .fileName(cv.getFileName())
                        .contentType(cv.getContentType())
                        .downloadUrl(minioStorageService.generatePresignedDownloadUrl(cv.getObjectKey()))
                        .valid(true)
                        .build())
                .orElse(InternalCvResponse.builder().cvId(cvId).valid(false).build());
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] getCvFileForInternalDownload(Long cvId) {
        CandidateCv cv = cvRepository.findById(cvId)
                .orElseThrow(() -> new ResourceNotFoundException("CV not found: " + cvId));
        return minioStorageService.downloadCv(cv.getObjectKey());
    }

    @Override
    public int notifyExpiringOpenToWorkStatuses() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime windowStart = now;
        LocalDateTime windowEnd = now.plusDays(3).plusHours(1);
        List<Candidate> expiringSoon = candidateRepository.findByOpenToWorkTrueAndOpenToWorkUntilBetweenAndWarningSentAtIsNull(windowStart, windowEnd);
        for (Candidate c : expiringSoon) {
            c.setWarningSentAt(now);
            notificationPublisher.publish(new com.rms.candidate.messaging.NotificationEvent(
                    null,
                    c.getUserUuid(),
                    "OPEN_TO_WORK_EXPIRING_SOON",
                    "CANDIDATE",
                    c.getUserUuid(),
                    "Trạng thái tìm việc sắp hết hạn",
                    "Trạng thái tìm việc của bạn sẽ hết hạn sau 3 ngày. Hãy gia hạn trong hồ sơ cá nhân để nhà tuyển dụng tiếp tục nhìn thấy bạn."
            ));
        }
        candidateRepository.saveAll(expiringSoon);
        return expiringSoon.size();
    }

    @Override
    public int expireOpenToWorkStatuses() {
        List<Candidate> expired = candidateRepository
                .findByOpenToWorkTrueAndOpenToWorkUntilBefore(LocalDateTime.now());
        expired.forEach(c -> {
            c.setOpenToWork(false);
            c.setOpenToWorkUntil(null);
            c.setWarningSentAt(null);
            notificationPublisher.publish(new com.rms.candidate.messaging.NotificationEvent(
                    null,
                    c.getUserUuid(),
                    "OPEN_TO_WORK_EXPIRED",
                    "CANDIDATE",
                    c.getUserUuid(),
                    "Trạng thái tìm việc đã hết hạn",
                    "Trạng thái tìm việc của bạn đã hết hạn và được chuyển về chế độ không tìm việc. Bạn có thể bật lại trong hồ sơ cá nhân."
            ));
        });
        candidateRepository.saveAll(expired);
        return expired.size();
    }

    @Override
    @Transactional(readOnly = true)
    public com.rms.candidate.dto.response.CandidateExportResponse exportData(UUID userUuid) {
        Candidate candidate = getOrCreateCandidate(userUuid);
        CandidateProfileResponse profile = mapper.toResponse(candidate);
        List<CandidateCvResponse> cvs = listCvsInternal(candidate);
        return com.rms.candidate.dto.response.CandidateExportResponse.builder()
                .profile(profile)
                .cvs(cvs)
                .exportedAt(java.time.Instant.now())
                .build();
    }

    @Override
    public void deleteAccount(UUID userUuid) {
        Candidate candidate = candidateRepository.findByUserUuid(userUuid).orElse(null);
        if (candidate != null) {
            log.info("Deactivating candidate account for ID: {} (UUID: {})", candidate.getId(), userUuid);
            candidate.setOpenToWork(false);
            candidate.setOpenToWorkUntil(null);
            candidateRepository.save(candidate);
        } else {
            log.info("Candidate not found for deactivation with UUID: {}", userUuid);
        }

        // Revoke IAM access & deactivate user
        iamServiceClient.deactivateUser(userUuid);
    }

    @Override
    public void anonymizeCandidate(UUID userUuid) {
        Candidate candidate = candidateRepository.findByUserUuid(userUuid).orElse(null);
        if (candidate == null) {
            log.info("Candidate not found for anonymization with UUID: {}", userUuid);
            return;
        }

        log.info("Executing candidate erasure and anonymization for ID: {} (UUID: {})", candidate.getId(), userUuid);

        // Delete CV files from MinIO & CV records
        List<CandidateCv> cvList = cvRepository.findByCandidateId(candidate.getId());
        for (CandidateCv cv : cvList) {
            try {
                minioStorageService.deleteObject(cv.getObjectKey());
            } catch (Exception e) {
                log.warn("Failed to delete CV file {} from MinIO: {}", cv.getObjectKey(), e.getMessage());
            }
        }
        cvRepository.deleteAll(cvList);

        // Anonymize PII
        candidate.setFullName("Anonymized Candidate");
        candidate.setEmail("anonymized_" + candidate.getId() + "@deleted.local");
        candidate.setPhone(null);
        candidate.setDateOfBirth(null);
        candidate.setGender(null);
        candidate.setAddress(null);
        candidate.setHeadline(null);
        candidate.setSummary(null);
        candidate.setAvatarUrl(null);
        candidate.setOpenToWork(false);
        candidate.setOpenToWorkUntil(null);

        // Clear sub-records
        candidate.getEducations().clear();
        candidate.getExperiences().clear();
        candidate.getSkills().clear();
        candidate.getCertificates().clear();
        candidate.getLanguages().clear();
        candidate.getPortfolioLinks().clear();

        candidateRepository.save(candidate);
    }

    // ---- helpers ----

    private Candidate getOrCreateCandidate(UUID userUuid) {
        return candidateRepository.findByUserUuid(userUuid)
                .orElseGet(() -> candidateRepository.save(Candidate.builder()
                        .userUuid(userUuid)
                        .userId(Math.abs(userUuid.getMostSignificantBits()))
                        .fullName("New Candidate")
                        .email("user-" + userUuid + "@placeholder.local")
                        .build()));
    }

    private Candidate getOrCreateCandidate(Long userId) {
        return candidateRepository.findByUserId(userId)
                .orElseGet(() -> candidateRepository.save(Candidate.builder()
                        .userId(userId)
                        .fullName("New Candidate")
                        .email("user" + userId + "@placeholder.local")
                        .build()));
    }

    private void ensureOwnership(Candidate candidate, CandidateCv cv) {
        if (!cv.getCandidate().getId().equals(candidate.getId())) {
            throw new ResourceNotFoundException("CV not found for this candidate");
        }
    }

    private CandidateCvResponse toCvResponse(CandidateCv cv) {
        return CandidateCvResponse.builder()
                .id(cv.getId())
                .fileName(cv.getFileName())
                .fileSize(cv.getFileSize())
                .contentType(cv.getContentType())
                .isDefault(cv.isDefault())
                .downloadUrl(minioStorageService.generatePresignedDownloadUrl(cv.getObjectKey()))
                .uploadedAt(cv.getUploadedAt())
                .build();
    }

    private void replaceEducations(Candidate candidate, List<CandidateProfileUpdateRequest.EducationRequest> items) {
        candidate.getEducations().clear();
        if (items != null) {
            items.forEach(dto -> candidate.getEducations().add(CandidateEducation.builder()
                    .candidate(candidate)
                    .schoolName(dto.getSchoolName())
                    .degree(dto.getDegree())
                    .fieldOfStudy(dto.getFieldOfStudy())
                    .startDate(dto.getStartDate())
                    .endDate(dto.getEndDate())
                    .description(dto.getDescription())
                    .build()));
        }
    }

    private void replaceExperiences(Candidate candidate, List<CandidateProfileUpdateRequest.ExperienceRequest> items) {
        candidate.getExperiences().clear();
        if (items != null) {
            items.forEach(dto -> candidate.getExperiences().add(CandidateExperience.builder()
                    .candidate(candidate)
                    .companyName(dto.getCompanyName())
                    .jobTitle(dto.getJobTitle())
                    .startDate(dto.getStartDate())
                    .endDate(dto.getEndDate())
                    .current(dto.isCurrent())
                    .description(dto.getDescription())
                    .build()));
        }
    }

    private void replaceSkills(Candidate candidate, List<CandidateProfileUpdateRequest.SkillRequest> items) {
        candidate.getSkills().clear();
        if (items != null) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (var dto : items) {
                if (dto.getSkillName() != null && !dto.getSkillName().trim().isEmpty()) {
                    String trimmed = dto.getSkillName().trim();
                    var skillOpt = skillRepository.findByNameIgnoreCase(trimmed);
                    if (skillOpt.isEmpty()) {
                        throw new org.springframework.web.server.ResponseStatusException(
                                org.springframework.http.HttpStatus.BAD_REQUEST,
                                "Unknown skill: " + trimmed + ". Skills must be selected from the predefined catalog.");
                    }
                    String officialName = skillOpt.get().getName();
                    String key = officialName.toLowerCase();
                    if (seen.add(key)) {
                        candidate.getSkills().add(CandidateSkill.builder()
                                .candidate(candidate)
                                .skillName(officialName)
                                .proficiency(dto.getProficiency())
                                .build());
                    }
                }
            }
        }
    }

    private void replaceCertificates(Candidate candidate, List<CandidateProfileUpdateRequest.CertificateRequest> items) {
        candidate.getCertificates().clear();
        if (items != null) {
            items.forEach(dto -> candidate.getCertificates().add(CandidateCertificate.builder()
                    .candidate(candidate)
                    .name(dto.getName())
                    .issuedBy(dto.getIssuedBy())
                    .issuedDate(dto.getIssuedDate())
                    .expiryDate(dto.getExpiryDate())
                    .credentialUrl(dto.getCredentialUrl())
                    .build()));
        }
    }

    private void replaceLanguages(Candidate candidate, List<CandidateProfileUpdateRequest.LanguageRequest> items) {
        candidate.getLanguages().clear();
        if (items != null) {
            items.forEach(dto -> candidate.getLanguages().add(CandidateLanguage.builder()
                    .candidate(candidate)
                    .language(dto.getLanguage())
                    .proficiency(dto.getProficiency())
                    .build()));
        }
    }

    private void replacePortfolioLinks(Candidate candidate, List<CandidateProfileUpdateRequest.PortfolioLinkRequest> items) {
        candidate.getPortfolioLinks().clear();
        if (items != null) {
            items.forEach(dto -> candidate.getPortfolioLinks().add(CandidatePortfolioLink.builder()
                    .candidate(candidate)
                    .title(dto.getTitle())
                    .url(dto.getUrl())
                    .build()));
        }
    }
}
