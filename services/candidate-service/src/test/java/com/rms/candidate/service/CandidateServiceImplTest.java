package com.rms.candidate.service;

import com.rms.candidate.client.AtsServiceClient;
import com.rms.candidate.client.IamServiceClient;
import com.rms.candidate.dto.request.CandidateProfileUpdateRequest;
import com.rms.candidate.dto.response.CandidateCvResponse;
import com.rms.candidate.dto.response.CandidateExportResponse;
import com.rms.candidate.dto.response.CandidateProfileResponse;
import com.rms.candidate.entity.Candidate;
import com.rms.candidate.entity.CandidateCv;
import com.rms.candidate.minio.MinioStorageService;
import com.rms.candidate.repository.CandidateCvRepository;
import com.rms.candidate.repository.CandidateRepository;
import com.rms.candidate.service.impl.CandidateServiceImpl;
import com.rms.common.exception.ErrorCode;
import com.rms.common.exception.RmsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CandidateServiceImplTest {

    @Mock private CandidateRepository candidateRepository;
    @Mock private CandidateCvRepository cvRepository;
    @Mock private com.rms.candidate.repository.SkillRepository skillRepository;
    @Mock private MinioStorageService minioStorageService;
    @Mock private AtsServiceClient atsServiceClient;
    @Mock private IamServiceClient iamServiceClient;
    @Mock private com.rms.candidate.messaging.NotificationPublisher notificationPublisher;

    private CandidateService candidateService;
    private Candidate candidate;

    @Test
    void matchingTextPutsShortHighSignalFieldsBeforeLongFreeText() {
        UUID uuid = candidate.getUserUuid();
        candidate.setHeadline("Java Developer");
        candidate.setSummary("Long personal summary");
        candidate.getSkills().add(com.rms.candidate.entity.CandidateSkill.builder().candidate(candidate).skillName("Java").build());
        candidate.getSkills().add(com.rms.candidate.entity.CandidateSkill.builder().candidate(candidate).skillName("Kafka").build());
        candidate.getExperiences().add(com.rms.candidate.entity.CandidateExperience.builder().candidate(candidate)
                .jobTitle("Backend Engineer").companyName("Lotus Labs").description("Built payment APIs").build());
        candidate.getEducations().add(com.rms.candidate.entity.CandidateEducation.builder().candidate(candidate)
                .schoolName("HUST").degree("BSc").fieldOfStudy("Computer Science").description("Thesis on NLP").build());
        when(candidateRepository.findByUserUuid(uuid)).thenReturn(Optional.of(candidate));

        String text = candidateService.getMatchingText(uuid);

        assertThat(text).isEqualTo("Java Developer. Java, Kafka. Backend Engineer - Lotus Labs. BSc Computer Science. "
                + "Long personal summary. Built payment APIs. Thesis on NLP");
    }

    @Test
    void matchingProfileSectionsJoinToExactlyTheMatchingText() {
        UUID uuid = candidate.getUserUuid();
        candidate.setHeadline("Java Developer");
        candidate.setSummary("Summary.");
        candidate.getSkills().add(com.rms.candidate.entity.CandidateSkill.builder().candidate(candidate).skillName("Java").build());
        candidate.getExperiences().add(com.rms.candidate.entity.CandidateExperience.builder().candidate(candidate)
                .jobTitle("Intern").companyName("A").description("Wrote tests").build());
        candidate.getExperiences().add(com.rms.candidate.entity.CandidateExperience.builder().candidate(candidate)
                .jobTitle("Backend Engineer").companyName("B").build());
        when(candidateRepository.findByUserUuid(uuid)).thenReturn(Optional.of(candidate));

        var profile = candidateService.getMatchingProfile(uuid);
        String joined = String.join(". ", profile.sections().stream().map(s -> s.text()).toList());

        assertThat(joined).isEqualTo(candidateService.getMatchingText(uuid));
        assertThat(profile.sections()).extracting(s -> s.key())
                .containsExactly("headline", "skills", "experienceTitles", "summary", "experienceDetails");
        assertThat(profile.sections().get(2).text()).isEqualTo("Intern - A. Backend Engineer - B");
        assertThat(profile.skills()).containsExactly("Java");
    }

    @Test
    void experienceYearsMergesOverlappingAndCurrentJobs() {
        var today = java.time.LocalDate.of(2026, 1, 1);
        var jobs = List.of(
                com.rms.candidate.dto.response.CandidateProfileResponse.ExperienceDto.builder()
                        .startDate(java.time.LocalDate.of(2020, 1, 1)).endDate(java.time.LocalDate.of(2022, 1, 1)).build(),
                // overlaps the first job by one year; must not be double counted
                com.rms.candidate.dto.response.CandidateProfileResponse.ExperienceDto.builder()
                        .startDate(java.time.LocalDate.of(2021, 1, 1)).endDate(java.time.LocalDate.of(2023, 1, 1)).build(),
                // current job with a gap before it
                com.rms.candidate.dto.response.CandidateProfileResponse.ExperienceDto.builder()
                        .startDate(java.time.LocalDate.of(2025, 1, 1)).current(true).build());

        assertThat(com.rms.candidate.service.impl.CandidateServiceImpl.experienceYears(jobs, today)).isEqualTo(4.0);
        assertThat(com.rms.candidate.service.impl.CandidateServiceImpl.experienceYears(List.of(), today)).isEqualTo(0.0);
    }

    @Test
    void recommendationsScoreTheJobServiceMatchingTextAndKeepRelevanceLevel() {
        UUID uuid = candidate.getUserUuid();
        candidate.setHeadline("Java Developer");
        when(candidateRepository.findByUserUuid(uuid)).thenReturn(Optional.of(candidate));
        var javaJob = new AtsServiceClient.JobSummary(1L, null, "Java Dev", "Acme", "HN", null, null, null,
                "FULL_TIME", "ONSITE", "PUBLISHED", List.of("Java"), null, null);
        var designJob = new AtsServiceClient.JobSummary(2L, null, "Designer", "Acme", "HN", null, null, null,
                "FULL_TIME", "ONSITE", "PUBLISHED", List.of("Figma"), null, null);
        when(atsServiceClient.publishedJobs()).thenReturn(List.of(
                new AtsServiceClient.MatchingJob(designJob, "Designer. Figma"),
                new AtsServiceClient.MatchingJob(javaJob, "Java Dev. Java. Spring requirements")));
        stubBatchScores(java.util.Map.of(
                "Designer. Figma", new AtsServiceClient.MatchResult(0.40, 15.8, 0, "Not Relevant"),
                "Java Dev. Java. Spring requirements", new AtsServiceClient.MatchResult(0.80, 61.3, 2, "Relevant")));

        var result = candidateService.recommendations(uuid);

        // The designer job is "Not Relevant" (level 0), so it is not recommended at all.
        assertThat(result).extracting(r -> r.job().id()).containsExactly(1L);
        assertThat(result.get(0).level()).isEqualTo(2);
        assertThat(result.get(0).label()).isEqualTo("Relevant");
        assertThat(result.get(0).percentage()).isEqualTo(61.3);
    }

    private static AtsServiceClient.JobSummary job(long id, java.time.LocalDateTime expiresAt) {
        return new AtsServiceClient.JobSummary(id, null, "Job " + id, "Acme", "HN", null, null, null,
                "FULL_TIME", "ONSITE", "PUBLISHED", List.of(), null, expiresAt);
    }

    private UUID candidateWithHeadline() {
        candidate.setHeadline("Java Developer");
        when(candidateRepository.findByUserUuid(candidate.getUserUuid())).thenReturn(Optional.of(candidate));
        return candidate.getUserUuid();
    }

    /** Fake AI batch endpoint: scores each job by looking its text up in {@code scores}; unknown texts fail. */
    private void stubBatchScores(java.util.Map<String, AtsServiceClient.MatchResult> scores) {
        when(atsServiceClient.matchBatch(eq("Java Developer"), any())).thenAnswer(invocation -> {
            List<AtsServiceClient.BatchJob> jobs = invocation.getArgument(1);
            return jobs.stream().map(batchJob -> {
                var score = scores.get(batchJob.text());
                if (score == null) throw new IllegalStateException("unexpected job text " + batchJob.text());
                return new AtsServiceClient.BatchResult(batchJob.id(), score.score(), score.percentage(),
                        score.level(), score.label());
            }).toList();
        });
    }

    @Test
    void recommendationsSkipAppliedAndExpiredJobsWithoutScoringThem() {
        UUID uuid = candidateWithHeadline();
        when(atsServiceClient.publishedJobs()).thenReturn(List.of(
                new AtsServiceClient.MatchingJob(job(1L, null), "applied"),
                new AtsServiceClient.MatchingJob(job(2L, java.time.LocalDateTime.now().minusDays(1)), "expired"),
                new AtsServiceClient.MatchingJob(job(3L, java.time.LocalDateTime.now().plusDays(5)), "open")));
        when(atsServiceClient.appliedJobIds(uuid)).thenReturn(List.of(1L));
        // Only "open" is known to the fake: scoring "applied" or "expired" would throw and fail the request.
        stubBatchScores(java.util.Map.of("open", new AtsServiceClient.MatchResult(0.8, 60, 2, "Relevant")));

        var result = candidateService.recommendations(uuid);

        assertThat(result).extracting(r -> r.job().id()).containsExactly(3L);
        verify(atsServiceClient, times(1)).matchBatch(eq("Java Developer"), argThat(jobs -> jobs.size() == 1));
    }

    @Test
    void allJobsAreScoredInOneCallPerBatch() {
        UUID uuid = candidateWithHeadline();
        int jobCount = CandidateServiceImpl.MATCH_BATCH_SIZE + 1;
        java.util.Map<String, AtsServiceClient.MatchResult> scores = new java.util.HashMap<>();
        List<AtsServiceClient.MatchingJob> jobs = new java.util.ArrayList<>();
        for (long id = 1; id <= jobCount; id++) {
            jobs.add(new AtsServiceClient.MatchingJob(job(id, null), "job " + id));
            scores.put("job " + id, new AtsServiceClient.MatchResult(0.7 + id / 10000.0, 30, 1, "Low Relevance"));
        }
        when(atsServiceClient.publishedJobs()).thenReturn(jobs);
        stubBatchScores(scores);

        var result = candidateService.recommendations(uuid);

        verify(atsServiceClient, times(2)).matchBatch(eq("Java Developer"), any());
        assertThat(result).hasSize(20);
        assertThat(result.get(0).job().id()).isEqualTo((long) jobCount); // highest score first
    }

    @Test
    void aFailedBatchIsSkippedAndTheOtherBatchesAreStillShown() {
        UUID uuid = candidateWithHeadline();
        List<AtsServiceClient.MatchingJob> jobs = new java.util.ArrayList<>();
        for (long id = 1; id <= CandidateServiceImpl.MATCH_BATCH_SIZE + 1; id++) {
            jobs.add(new AtsServiceClient.MatchingJob(job(id, null), "job " + id));
        }
        when(atsServiceClient.publishedJobs()).thenReturn(jobs);
        // The first batch (200 jobs) fails; only the job in the second batch can be scored.
        stubBatchScores(java.util.Map.of("job " + jobs.size(), new AtsServiceClient.MatchResult(0.7, 30, 1, "Low Relevance")));

        assertThat(candidateService.recommendations(uuid)).extracting(r -> r.job().id())
                .containsExactly((long) jobs.size());
    }

    @Test
    void recommendationsAreUnavailableWhenEveryBatchFails() {
        UUID uuid = candidateWithHeadline();
        when(atsServiceClient.publishedJobs()).thenReturn(List.of(new AtsServiceClient.MatchingJob(job(1L, null), "x")));
        when(atsServiceClient.matchBatch(eq("Java Developer"), any())).thenThrow(new IllegalStateException("AI down"));

        assertThatThrownBy(() -> candidateService.recommendations(uuid))
                .isInstanceOf(RmsException.class)
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_SERVICE_UNAVAILABLE);
    }

    @Test
    void recommendationsAreUnavailableWhenJobServiceFails() {
        UUID uuid = candidateWithHeadline();
        when(atsServiceClient.publishedJobs()).thenThrow(new IllegalStateException("connection refused"));

        assertThatThrownBy(() -> candidateService.recommendations(uuid))
                .isInstanceOf(RmsException.class)
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_SERVICE_UNAVAILABLE);
    }

    @BeforeEach
    void setUp() {
        candidateService = new CandidateServiceImpl(
                candidateRepository,
                cvRepository,
                skillRepository,
                minioStorageService,
                new CandidateMapper(),
                atsServiceClient,
                iamServiceClient,
                notificationPublisher
        );

        candidate = Candidate.builder()
                .id(1L)
                .userId(100L)
                .userUuid(UUID.fromString("00000000-0000-0000-0000-000000000100"))
                .fullName("John Doe")
                .email("john@example.com")
                .phone("+84901234567")
                .build();
    }

    @Test
    void uploadValidPdfCvSuccess() {
        when(candidateRepository.findByUserId(100L)).thenReturn(Optional.of(candidate));
        when(cvRepository.countByCandidateId(1L)).thenReturn(1L);
        when(minioStorageService.uploadCv(eq(1L), any())).thenReturn("cvs/1/test.pdf");
        when(minioStorageService.generatePresignedDownloadUrl(any())).thenReturn("http://download-url");

        byte[] validPdfBytes = new byte[] {0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x34}; // "%PDF-1.4"
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", "application/pdf", validPdfBytes);

        when(cvRepository.save(any(CandidateCv.class))).thenAnswer(inv -> {
            CandidateCv cv = inv.getArgument(0);
            cv.setId(50L);
            return cv;
        });

        CandidateCvResponse response = candidateService.uploadCv(100L, file, false);

        assertThat(response.getId()).isEqualTo(50L);
        assertThat(response.getFileName()).isEqualTo("resume.pdf");
        verify(minioStorageService).uploadCv(eq(1L), any());
    }

    @Test
    void uploadCvAsDefaultClearsOldDefaultInDatabaseBeforeInsert() {
        CandidateCv oldDefault = CandidateCv.builder().id(40L).candidate(candidate).isDefault(true).build();
        when(candidateRepository.findByUserId(100L)).thenReturn(Optional.of(candidate));
        when(cvRepository.countByCandidateId(1L)).thenReturn(1L);
        when(cvRepository.findByCandidateIdAndIsDefaultTrue(1L)).thenReturn(Optional.of(oldDefault));
        when(minioStorageService.uploadCv(eq(1L), any())).thenReturn("cvs/1/new.pdf");
        when(cvRepository.save(any(CandidateCv.class))).thenAnswer(inv -> inv.getArgument(0));

        byte[] validPdfBytes = new byte[] {0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x34};
        MockMultipartFile file = new MockMultipartFile("file", "new.pdf", "application/pdf", validPdfBytes);

        CandidateCvResponse response = candidateService.uploadCv(100L, file, true);

        // The unique index allows one default CV per candidate, and the new row is inserted at once,
        // so the old default must be flushed as non-default before the insert.
        var order = inOrder(cvRepository);
        order.verify(cvRepository).saveAndFlush(oldDefault);
        order.verify(cvRepository).save(any(CandidateCv.class));
        assertThat(oldDefault.isDefault()).isFalse();
        assertThat(response.isDefault()).isTrue();
    }

    @Test
    void uploadCvFailsWhenFileSizeExceeds5Mb() {
        when(candidateRepository.findByUserId(100L)).thenReturn(Optional.of(candidate));

        byte[] largeBytes = new byte[5_242_881]; // 5MB + 1 byte
        largeBytes[0] = 0x25; largeBytes[1] = 0x50; largeBytes[2] = 0x44; largeBytes[3] = 0x46;
        MockMultipartFile file = new MockMultipartFile("file", "large.pdf", "application/pdf", largeBytes);

        assertThatThrownBy(() -> candidateService.uploadCv(100L, file, false))
                .isInstanceOf(RmsException.class)
                .satisfies(e -> assertThat(((RmsException) e).getErrorCode()).isEqualTo(ErrorCode.ERR_FILE_TOO_LARGE));
    }

    @Test
    void uploadCvFailsWhenMagicBytesAreInvalid() {
        when(candidateRepository.findByUserId(100L)).thenReturn(Optional.of(candidate));

        byte[] fakePdfBytes = "NOT A PDF FILE".getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "fake.pdf", "application/pdf", fakePdfBytes);

        assertThatThrownBy(() -> candidateService.uploadCv(100L, file, false))
                .isInstanceOf(RmsException.class)
                .satisfies(e -> assertThat(((RmsException) e).getErrorCode()).isEqualTo(ErrorCode.ERR_INVALID_FILE_TYPE));
    }

    @Test
    void uploadCvFailsWhenCvCapOf3IsReached() {
        when(candidateRepository.findByUserId(100L)).thenReturn(Optional.of(candidate));
        when(cvRepository.countByCandidateId(1L)).thenReturn(3L);

        byte[] validPdfBytes = new byte[] {0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x34};
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", "application/pdf", validPdfBytes);

        assertThatThrownBy(() -> candidateService.uploadCv(100L, file, false))
                .isInstanceOf(RmsException.class)
                .satisfies(e -> assertThat(((RmsException) e).getErrorCode()).isEqualTo(ErrorCode.ERR_CV_LIMIT_EXCEEDED));
    }

    @Test
    void deleteCvFailsWhenCvIsInUseInActiveApplication() {
        CandidateCv cv = CandidateCv.builder()
                .id(10L)
                .candidate(candidate)
                .objectKey("cvs/1/cv1.pdf")
                .build();

        when(candidateRepository.findByUserId(100L)).thenReturn(Optional.of(candidate));
        when(cvRepository.findById(10L)).thenReturn(Optional.of(cv));
        when(atsServiceClient.isCvInUse(10L)).thenReturn(true);

        assertThatThrownBy(() -> candidateService.deleteCv(100L, 10L))
                .isInstanceOf(RmsException.class)
                .satisfies(e -> assertThat(((RmsException) e).getErrorCode()).isEqualTo(ErrorCode.ERR_CV_IN_USE));
    }

    @Test
    void deleteDefaultCvReassignsDefaultToRemainingCv() {
        CandidateCv cv1 = CandidateCv.builder()
                .id(10L)
                .candidate(candidate)
                .objectKey("cvs/1/cv1.pdf")
                .isDefault(true)
                .build();

        CandidateCv cv2 = CandidateCv.builder()
                .id(20L)
                .candidate(candidate)
                .objectKey("cvs/1/cv2.pdf")
                .isDefault(false)
                .build();

        when(candidateRepository.findByUserId(100L)).thenReturn(Optional.of(candidate));
        when(cvRepository.findById(10L)).thenReturn(Optional.of(cv1));
        when(atsServiceClient.isCvInUse(10L)).thenReturn(false);
        when(cvRepository.findByCandidateId(1L)).thenReturn(List.of(cv2));

        candidateService.deleteCv(100L, 10L);

        verify(minioStorageService).deleteObject("cvs/1/cv1.pdf");
        verify(cvRepository).delete(cv1);
        assertThat(cv2.isDefault()).isTrue();
        verify(cvRepository).save(cv2);
    }

    @Test
    void exportDataReturnsStructuredPersonalData() {
        UUID userUuid = UUID.fromString("00000000-0000-0000-0000-000000000100");
        when(candidateRepository.findByUserUuid(userUuid)).thenReturn(Optional.of(candidate));
        when(cvRepository.findByCandidateId(1L)).thenReturn(List.of());

        CandidateExportResponse exportResponse = candidateService.exportData(userUuid);

        assertThat(exportResponse).isNotNull();
        assertThat(exportResponse.getProfile().getFullName()).isEqualTo("John Doe");
        assertThat(exportResponse.getProfile().getEmail()).isEqualTo("john@example.com");
        assertThat(exportResponse.getExportedAt()).isNotNull();
    }

    @Test
    void deleteAccountDeactivatesUserWithoutImmediateAnonymization() {
        UUID userUuid = UUID.fromString("00000000-0000-0000-0000-000000000100");
        candidate.setOpenToWork(true);
        when(candidateRepository.findByUserUuid(userUuid)).thenReturn(Optional.of(candidate));

        candidateService.deleteAccount(userUuid);

        verify(iamServiceClient).deactivateUser(userUuid);
        verify(minioStorageService, never()).deleteObject(any());
        verify(cvRepository, never()).deleteAll(anyList());
        assertThat(candidate.getFullName()).isEqualTo("John Doe");
        assertThat(candidate.getEmail()).isEqualTo("john@example.com");
        assertThat(candidate.isOpenToWork()).isFalse();
        verify(candidateRepository).save(candidate);
    }

    @Test
    void anonymizeCandidateErasesCvsAndAnonymizesPii() {
        UUID userUuid = UUID.fromString("00000000-0000-0000-0000-000000000100");
        CandidateCv cv = CandidateCv.builder()
                .id(11L)
                .candidate(candidate)
                .objectKey("cvs/1/cv.pdf")
                .build();

        when(candidateRepository.findByUserUuid(userUuid)).thenReturn(Optional.of(candidate));
        when(cvRepository.findByCandidateId(1L)).thenReturn(List.of(cv));

        candidateService.anonymizeCandidate(userUuid);

        verify(minioStorageService).deleteObject("cvs/1/cv.pdf");
        verify(cvRepository).deleteAll(anyList());
        assertThat(candidate.getFullName()).isEqualTo("Anonymized Candidate");
        assertThat(candidate.getEmail()).contains("anonymized_1@deleted.local");
        assertThat(candidate.getPhone()).isNull();
        verify(candidateRepository).save(candidate);
    }

    @Test
    void openToWorkWarningAndExpiryPublishesNotifications() {
        candidate.setOpenToWork(true);
        candidate.setOpenToWorkUntil(java.time.LocalDateTime.now().minusHours(1));

        when(candidateRepository.findByOpenToWorkTrueAndOpenToWorkUntilBetweenAndWarningSentAtIsNull(any(), any()))
                .thenReturn(List.of(candidate));
        when(candidateRepository.findByOpenToWorkTrueAndOpenToWorkUntilBefore(any()))
                .thenReturn(List.of(candidate));

        int warningCount = candidateService.notifyExpiringOpenToWorkStatuses();
        assertThat(warningCount).isEqualTo(1);

        int expireCount = candidateService.expireOpenToWorkStatuses();
        assertThat(expireCount).isEqualTo(1);

        verify(notificationPublisher, times(2)).publish(any(com.rms.candidate.messaging.NotificationEvent.class));
        assertThat(candidate.isOpenToWork()).isFalse();
    }

    @Test
    void submittingKnownSkillSucceeds() {
        when(candidateRepository.findByUserId(100L)).thenReturn(Optional.of(candidate));
        when(candidateRepository.save(any(Candidate.class))).thenAnswer(inv -> inv.getArgument(0));
        when(skillRepository.findByNameIgnoreCase("Java"))
                .thenReturn(Optional.of(new com.rms.candidate.entity.Skill(1L, "Java")));

        CandidateProfileUpdateRequest request = new CandidateProfileUpdateRequest();
        CandidateProfileUpdateRequest.SkillRequest skillReq = new CandidateProfileUpdateRequest.SkillRequest();
        skillReq.setSkillName("Java");
        skillReq.setProficiency("EXPERT");
        request.setSkills(List.of(skillReq));

        CandidateProfileResponse response = candidateService.updateProfile(100L, request);
        assertThat(response.getSkills()).hasSize(1);
        assertThat(response.getSkills().get(0).getSkillName()).isEqualTo("Java");
    }

    @Test
    void submittingUnknownSkillThrows400() {
        when(candidateRepository.findByUserId(100L)).thenReturn(Optional.of(candidate));
        when(skillRepository.findByNameIgnoreCase("UnknownSkill123")).thenReturn(Optional.empty());

        CandidateProfileUpdateRequest request = new CandidateProfileUpdateRequest();
        CandidateProfileUpdateRequest.SkillRequest skillReq = new CandidateProfileUpdateRequest.SkillRequest();
        skillReq.setSkillName("UnknownSkill123");
        skillReq.setProficiency("BEGINNER");
        request.setSkills(List.of(skillReq));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> candidateService.updateProfile(100L, request))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .satisfies(e -> {
                    org.springframework.web.server.ResponseStatusException rse = (org.springframework.web.server.ResponseStatusException) e;
                    assertThat(rse.getStatusCode().value()).isEqualTo(400);
                });
    }

    private static AtsServiceClient.JobMatchingDetails jobDetails(String status) {
        return new AtsServiceClient.JobMatchingDetails(7L, UUID.randomUUID(), "Java Dev", "Build APIs", "2 years Java",
                List.of("Java", "Spring Boot"), "Java Dev. Java, Spring Boot. 2 years Java. Build APIs", "JUNIOR", status);
    }

    @Test
    void explainRecommendationSendsTheProfileSectionsAndJobPartsAndAddsMissingSkills() {
        UUID uuid = candidateWithHeadline();
        when(atsServiceClient.jobMatchingDetails(7L)).thenReturn(jobDetails("PUBLISHED"));
        var section = new AtsServiceClient.SectionContribution("headline", "Tiêu đề hồ sơ", "Java Developer",
                0, 0.8, false, false, null);
        when(atsServiceClient.explain(eq("Java Dev. Java, Spring Boot. 2 years Java. Build APIs"), any(), any()))
                .thenReturn(new AtsServiceClient.ExplainResult(0.8, 61.3, 2, "Relevant", List.of(section)));

        var result = candidateService.explainRecommendation(uuid, 7L);

        assertThat(result.percentage()).isEqualTo(61.3);
        assertThat(result.sections()).containsExactly(section);
        assertThat(result.skills().missing()).containsExactly("Java", "Spring Boot");
        assertThat(result.seniority().jobLevel()).isEqualTo("JUNIOR");
        verify(atsServiceClient).explain(any(),
                argThat(sections -> sections.size() == 1 && sections.get(0).text().equals("Java Developer")),
                argThat(parts -> parts.stream().map(AtsServiceClient.ExplainSection::key).toList()
                        .equals(List.of("title", "skills", "requirements", "description"))));
    }

    @Test
    void onlyPublishedJobsCanBeExplained() {
        UUID uuid = candidateWithHeadline();
        when(atsServiceClient.jobMatchingDetails(7L)).thenReturn(jobDetails("CLOSED"));

        assertThatThrownBy(() -> candidateService.explainRecommendation(uuid, 7L))
                .isInstanceOf(RmsException.class)
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_RESOURCE_NOT_FOUND);
        verify(atsServiceClient, never()).explain(any(), any(), any());
    }

    @Test
    void anUnknownJobIsNotFound() {
        UUID uuid = candidateWithHeadline();
        when(atsServiceClient.jobMatchingDetails(7L)).thenThrow(org.springframework.web.client.HttpClientErrorException
                .create(org.springframework.http.HttpStatus.NOT_FOUND, "Not Found", null, null, null));

        assertThatThrownBy(() -> candidateService.explainRecommendation(uuid, 7L))
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_RESOURCE_NOT_FOUND);
    }

    @Test
    void explanationIsUnavailableWhenTheAiServiceFails() {
        UUID uuid = candidateWithHeadline();
        when(atsServiceClient.jobMatchingDetails(7L)).thenReturn(jobDetails("PUBLISHED"));
        when(atsServiceClient.explain(any(), any(), any())).thenThrow(new IllegalStateException("AI down"));

        assertThatThrownBy(() -> candidateService.explainRecommendation(uuid, 7L))
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_SERVICE_UNAVAILABLE);
    }
}
