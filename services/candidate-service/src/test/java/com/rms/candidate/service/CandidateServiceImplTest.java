package com.rms.candidate.service;

import com.rms.candidate.client.AtsServiceClient;
import com.rms.candidate.client.IamServiceClient;
import com.rms.candidate.dto.request.CandidateProfileUpdateRequest;
import com.rms.candidate.dto.response.CandidateCvResponse;
import com.rms.candidate.dto.response.CandidateExportResponse;
import com.rms.candidate.dto.response.CandidateProfileResponse;
import com.rms.candidate.entity.Candidate;
import com.rms.candidate.entity.CandidateCv;
import com.rms.candidate.entity.CvParsedContent;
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

    private static final AtsServiceClient.CvParseResult PARSED_OK = new AtsServiceClient.CvParseResult(1, "OK", null,
            List.of(new CvParsedContent.Section("headline", "Chức danh trong CV", "Java Developer"),
                    new CvParsedContent.Section("skills", "Kỹ năng", "Java, Kafka")),
            List.of("Java", "Kafka"), List.of(new CvParsedContent.Period("2024-01", null)));

    private static final byte[] PDF = new byte[] {0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x34}; // "%PDF-1.4"

    /** A default CV already parsed by the current parser version, whose matching text is "Java Developer". */
    private UUID candidateWithCv() {
        CandidateCv cv = parsedCv(10L, "Java Developer");
        when(candidateRepository.findByUserUuid(candidate.getUserUuid())).thenReturn(Optional.of(candidate));
        when(cvRepository.findByCandidateIdAndIsDefaultTrue(1L)).thenReturn(Optional.of(cv));
        when(atsServiceClient.cvParserVersion()).thenReturn(1);
        return candidate.getUserUuid();
    }

    private CandidateCv parsedCv(long id, String headline) {
        return CandidateCv.builder().id(id).candidate(candidate).objectKey("cvs/1/" + id + ".pdf").isDefault(true)
                .parseStatus("OK").parserVersion(1)
                .parsedSections(List.of(new CvParsedContent.Section("headline", "Chức danh trong CV", headline)))
                .parsedSkills(List.of()).experiencePeriods(List.of()).build();
    }

    @Test
    void cvMatchingProfileServesTheStoredParseInModelOrder() {
        CandidateCv cv = parsedCv(10L, "Java Developer");
        cv.setParsedSections(PARSED_OK.sections());
        cv.setParsedSkills(PARSED_OK.skills());
        cv.setExperiencePeriods(List.of(new CvParsedContent.Period("2020-01", "2022-01")));
        when(cvRepository.findById(10L)).thenReturn(Optional.of(cv));
        when(atsServiceClient.cvParserVersion()).thenReturn(1);

        var profile = candidateService.getCvMatchingProfile(10L);

        assertThat(profile.sections()).extracting(s -> s.key()).containsExactly("headline", "skills");
        assertThat(profile.text()).isEqualTo("Java Developer. Java, Kafka");
        assertThat(profile.skills()).containsExactly("Java", "Kafka");
        assertThat(profile.experienceYears()).isEqualTo(2.0);
        assertThat(profile.scorable()).isTrue();
        verify(atsServiceClient, never()).parseCv(any(), any());
    }

    @Test
    void unscoredSectionsStayOutOfTheModelTextButFeedTheSkillCheck() {
        CandidateCv cv = parsedCv(10L, "Java Developer");
        cv.setParsedSections(List.of(
                new CvParsedContent.Section("headline", "Chức danh trong CV", "Java Developer", true),
                new CvParsedContent.Section("projects", "Dự án", "Booking API with Spring Boot", false)));
        when(cvRepository.findById(10L)).thenReturn(Optional.of(cv));
        when(atsServiceClient.cvParserVersion()).thenReturn(1);

        var profile = candidateService.getCvMatchingProfile(10L);

        assertThat(profile.sections()).extracting(s -> s.key()).containsExactly("headline");
        assertThat(profile.text()).isEqualTo("Java Developer");
        assertThat(profile.skillText()).isEqualTo("Java Developer. Booking API with Spring Boot");
    }

    @Test
    void aCvUploadedBeforeParsingExistedIsParsedFromStorageOnFirstUse() {
        CandidateCv legacy = CandidateCv.builder().id(10L).candidate(candidate).objectKey("cvs/1/old.pdf").build();
        when(cvRepository.findById(10L)).thenReturn(Optional.of(legacy));
        when(atsServiceClient.cvParserVersion()).thenReturn(1);
        when(minioStorageService.downloadCv("cvs/1/old.pdf")).thenReturn(PDF);
        when(atsServiceClient.parseCv(PDF, "John Doe")).thenReturn(PARSED_OK);
        when(cvRepository.save(legacy)).thenReturn(legacy);

        var profile = candidateService.getCvMatchingProfile(10L);

        assertThat(profile.text()).isEqualTo("Java Developer. Java, Kafka");
        assertThat(legacy.getParseStatus()).isEqualTo("OK");
        assertThat(legacy.getParserVersion()).isEqualTo(1);
        verify(cvRepository).save(legacy);
    }

    @Test
    void aCvParsedByAnOlderParserIsParsedAgain() {
        CandidateCv cv = parsedCv(10L, "Old text");
        when(cvRepository.findById(10L)).thenReturn(Optional.of(cv));
        when(atsServiceClient.cvParserVersion()).thenReturn(2);
        when(minioStorageService.downloadCv(any())).thenReturn(PDF);
        when(atsServiceClient.parseCv(PDF, "John Doe")).thenReturn(new AtsServiceClient.CvParseResult(2, "OK", null,
                List.of(new CvParsedContent.Section("headline", "Chức danh trong CV", "New text")), List.of(), List.of()));
        when(cvRepository.save(cv)).thenReturn(cv);

        assertThat(candidateService.getCvMatchingProfile(10L).text()).isEqualTo("New text");
    }

    @Test
    void anOlderParseIsKeptWhenTheAiServiceCannotParseAgain() {
        CandidateCv cv = parsedCv(10L, "Old text");
        when(cvRepository.findById(10L)).thenReturn(Optional.of(cv));
        when(atsServiceClient.cvParserVersion()).thenReturn(2);
        when(minioStorageService.downloadCv(any())).thenReturn(PDF);
        when(atsServiceClient.parseCv(any(), any())).thenThrow(new IllegalStateException("AI down"));

        assertThat(candidateService.getCvMatchingProfile(10L).text()).isEqualTo("Old text");
    }

    @Test
    void aNeverParsedCvIsUnavailableWhileTheAiServiceIsDown() {
        CandidateCv legacy = CandidateCv.builder().id(10L).candidate(candidate).objectKey("cvs/1/old.pdf").build();
        when(cvRepository.findById(10L)).thenReturn(Optional.of(legacy));
        when(atsServiceClient.cvParserVersion()).thenThrow(new IllegalStateException("AI down"));
        when(minioStorageService.downloadCv(any())).thenReturn(PDF);
        when(atsServiceClient.parseCv(any(), any())).thenThrow(new IllegalStateException("AI down"));

        assertThatThrownBy(() -> candidateService.getCvMatchingProfile(10L))
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_SERVICE_UNAVAILABLE);
    }

    @Test
    void experienceYearsMergesOverlappingAndOngoingPeriods() {
        var today = java.time.LocalDate.of(2026, 1, 1);
        var periods = List.of(
                new CvParsedContent.Period("2020-01", "2022-01"),
                new CvParsedContent.Period("2021-01", "2023-01"), // overlaps the first one by a year
                new CvParsedContent.Period("2025-01", null),      // ongoing, after a gap
                new CvParsedContent.Period("bad", null));          // ignored

        assertThat(CandidateServiceImpl.experienceYearsFromPeriods(periods, today)).isEqualTo(4.0);
        assertThat(CandidateServiceImpl.experienceYearsFromPeriods(List.of(), today)).isEqualTo(0.0);
    }

    @Test
    void recommendationsNeedACv() {
        when(candidateRepository.findByUserUuid(candidate.getUserUuid())).thenReturn(Optional.of(candidate));
        when(cvRepository.findByCandidateIdAndIsDefaultTrue(1L)).thenReturn(Optional.empty());

        assertThat(candidateService.recommendations(candidate.getUserUuid())).isEmpty();
        verify(atsServiceClient, never()).publishedJobs();
    }

    @Test
    void anUnreadableDefaultCvGetsNoRecommendations() {
        CandidateCv cv = parsedCv(10L, "x");
        cv.setParseStatus("UNREADABLE");
        cv.setParsedSections(List.of());
        when(candidateRepository.findByUserUuid(candidate.getUserUuid())).thenReturn(Optional.of(candidate));
        when(cvRepository.findByCandidateIdAndIsDefaultTrue(1L)).thenReturn(Optional.of(cv));
        when(atsServiceClient.cvParserVersion()).thenReturn(1);

        assertThat(candidateService.recommendations(candidate.getUserUuid())).isEmpty();
        verify(atsServiceClient, never()).publishedJobs();
    }

    @Test
    void recommendationsScoreTheJobServiceMatchingTextAndKeepRelevanceLevel() {
        UUID uuid = candidateWithCv();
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
        UUID uuid = candidateWithCv();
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
        UUID uuid = candidateWithCv();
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
        UUID uuid = candidateWithCv();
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
        UUID uuid = candidateWithCv();
        when(atsServiceClient.publishedJobs()).thenReturn(List.of(new AtsServiceClient.MatchingJob(job(1L, null), "x")));
        when(atsServiceClient.matchBatch(eq("Java Developer"), any())).thenThrow(new IllegalStateException("AI down"));

        assertThatThrownBy(() -> candidateService.recommendations(uuid))
                .isInstanceOf(RmsException.class)
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_SERVICE_UNAVAILABLE);
    }

    @Test
    void recommendationsAreUnavailableWhenJobServiceFails() {
        UUID uuid = candidateWithCv();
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
        when(atsServiceClient.parseCv(any(), eq("John Doe"))).thenReturn(PARSED_OK);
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
        assertThat(response.getParseStatus()).isEqualTo("OK");
        verify(minioStorageService).uploadCv(eq(1L), any());
        verify(cvRepository).save(argThat(cv -> cv.getParsedSections().equals(PARSED_OK.sections())
                && cv.getParsedSkills().equals(List.of("Java", "Kafka")) && cv.getParserVersion() == 1));
    }

    @Test
    void anUnreadableCvIsRejectedAndNothingIsStored() {
        when(candidateRepository.findByUserId(100L)).thenReturn(Optional.of(candidate));
        when(cvRepository.countByCandidateId(1L)).thenReturn(0L);
        when(atsServiceClient.parseCv(any(), any())).thenReturn(
                new AtsServiceClient.CvParseResult(1, "UNREADABLE", "too_little_text", List.of(), List.of(), List.of()));
        MockMultipartFile file = new MockMultipartFile("file", "scan.pdf", "application/pdf", PDF);

        assertThatThrownBy(() -> candidateService.uploadCv(100L, file, false))
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_CV_UNREADABLE);
        verify(minioStorageService, never()).uploadCv(any(), any());
        verify(cvRepository, never()).save(any());
    }

    @Test
    void uploadIsUnavailableWhileTheAiServiceIsDown() {
        when(candidateRepository.findByUserId(100L)).thenReturn(Optional.of(candidate));
        when(cvRepository.countByCandidateId(1L)).thenReturn(0L);
        when(atsServiceClient.parseCv(any(), any())).thenThrow(new IllegalStateException("connection refused"));
        MockMultipartFile file = new MockMultipartFile("file", "cv.pdf", "application/pdf", PDF);

        assertThatThrownBy(() -> candidateService.uploadCv(100L, file, false))
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_SERVICE_UNAVAILABLE);
        verify(minioStorageService, never()).uploadCv(any(), any());
    }

    @Test
    void explainingARecommendationNeedsACv() {
        when(candidateRepository.findByUserUuid(candidate.getUserUuid())).thenReturn(Optional.of(candidate));
        when(cvRepository.findByCandidateIdAndIsDefaultTrue(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> candidateService.explainRecommendation(candidate.getUserUuid(), 7L))
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_VALIDATION_FAILED);
        verify(atsServiceClient, never()).explain(any(), any(), any());
    }

    @Test
    void uploadCvAsDefaultClearsOldDefaultInDatabaseBeforeInsert() {
        CandidateCv oldDefault = CandidateCv.builder().id(40L).candidate(candidate).isDefault(true).build();
        when(candidateRepository.findByUserId(100L)).thenReturn(Optional.of(candidate));
        when(cvRepository.countByCandidateId(1L)).thenReturn(1L);
        when(cvRepository.findByCandidateIdAndIsDefaultTrue(1L)).thenReturn(Optional.of(oldDefault));
        when(atsServiceClient.parseCv(any(), any())).thenReturn(PARSED_OK);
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
    void explainRecommendationSendsTheCvSectionsAndJobPartsAndAddsMissingSkills() {
        UUID uuid = candidateWithCv();
        when(atsServiceClient.jobMatchingDetails(7L)).thenReturn(jobDetails("PUBLISHED"));
        var section = new AtsServiceClient.SectionContribution("headline", "Chức danh trong CV", "Java Developer",
                0, 0.8, false, false, null);
        when(atsServiceClient.explain(eq("Java Dev. Java, Spring Boot. 2 years Java. Build APIs"), any(), any()))
                .thenReturn(new AtsServiceClient.ExplainResult(0.8, 61.3, 2, "Relevant", List.of(section)));

        var result = candidateService.explainRecommendation(uuid, 7L);

        assertThat(result.percentage()).isEqualTo(61.3);
        assertThat(result.sections()).containsExactly(section);
        // "Java" appears in the CV text, so it counts as matched; "Spring Boot" appears nowhere.
        assertThat(result.skills().matched()).containsExactly("Java");
        assertThat(result.skills().missing()).containsExactly("Spring Boot");
        assertThat(result.seniority().jobLevel()).isEqualTo("JUNIOR");
        verify(atsServiceClient).explain(any(),
                argThat(sections -> sections.size() == 1 && sections.get(0).text().equals("Java Developer")),
                argThat(parts -> parts.stream().map(AtsServiceClient.ExplainSection::key).toList()
                        .equals(List.of("title", "skills", "requirements", "description"))));
    }

    @Test
    void onlyPublishedJobsCanBeExplained() {
        UUID uuid = candidateWithCv();
        when(atsServiceClient.jobMatchingDetails(7L)).thenReturn(jobDetails("CLOSED"));

        assertThatThrownBy(() -> candidateService.explainRecommendation(uuid, 7L))
                .isInstanceOf(RmsException.class)
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_RESOURCE_NOT_FOUND);
        verify(atsServiceClient, never()).explain(any(), any(), any());
    }

    @Test
    void anUnknownJobIsNotFound() {
        UUID uuid = candidateWithCv();
        when(atsServiceClient.jobMatchingDetails(7L)).thenThrow(org.springframework.web.client.HttpClientErrorException
                .create(org.springframework.http.HttpStatus.NOT_FOUND, "Not Found", null, null, null));

        assertThatThrownBy(() -> candidateService.explainRecommendation(uuid, 7L))
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_RESOURCE_NOT_FOUND);
    }

    @Test
    void explanationIsUnavailableWhenTheAiServiceFails() {
        UUID uuid = candidateWithCv();
        when(atsServiceClient.jobMatchingDetails(7L)).thenReturn(jobDetails("PUBLISHED"));
        when(atsServiceClient.explain(any(), any(), any())).thenThrow(new IllegalStateException("AI down"));

        assertThatThrownBy(() -> candidateService.explainRecommendation(uuid, 7L))
                .extracting(e -> ((RmsException) e).getErrorCode())
                .isEqualTo(ErrorCode.ERR_SERVICE_UNAVAILABLE);
    }
}
