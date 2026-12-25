package com.rms.ats.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rms.ats.exception.ApiExceptionHandler.ApiException;
import com.rms.ats.dto.ApplicationDtos.SubmitApplicationRequest;
import com.rms.ats.config.RequestContext;
import com.rms.ats.entity.Application;
import com.rms.ats.entity.ApplicationStatus;
import com.rms.ats.entity.PipelineStage;
import com.rms.ats.client.InternalServiceClient;
import com.rms.ats.messaging.NotificationPublisher;
import com.rms.ats.repository.ApplicationRepository;
import com.rms.ats.repository.ApplicationStageHistoryRepository;
import com.rms.ats.repository.AuditLogRepository;
import com.rms.ats.repository.IdempotencyKeyRepository;
import com.rms.ats.repository.PipelineStageRepository;

@ExtendWith(MockitoExtension.class)
class ApplicationServiceTest {

    private static final UUID CANDIDATE_ID = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_ID = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final Long JOB_NUMERIC_ID = 4L;
    private static final Long CV_NUMERIC_ID = 2L;
    private static final UUID JOB_ID = new UUID(0L, JOB_NUMERIC_ID);
    private static final UUID CV_ID = new UUID(1L, CV_NUMERIC_ID);
    private static final String IDEMPOTENCY_KEY = "50000000-0000-4000-8000-000000000001";

    @Mock private ApplicationRepository applications;
    @Mock private PipelineStageRepository stages;
    @Mock private ApplicationStageHistoryRepository history;
    @Mock private AuditService auditService;
    @Mock private IdempotencyKeyRepository idempotencyKeys;
    @Mock private InternalServiceClient internalClient;
    @Mock private NotificationPublisher notifications;

    private ApplicationService service;

    @BeforeEach
    void setUp() {
        service = new ApplicationService(applications, stages, history, auditService, idempotencyKeys,
                internalClient, notifications, new ObjectMapper());
    }

    @AfterEach
    void clearContext() {
        RequestContext.clear();
    }

    @Test
    void internalApplicationContextUsesOnlyTheEmployerTenantAndDoesNotEnrichTheResponse() {
        UUID applicationId = UUID.randomUUID();
        RequestContext.set(UUID.randomUUID(), TENANT_ID, "RECRUITER");
        Application application = new Application();
        application.setTenantId(TENANT_ID);
        application.setCandidateId(CANDIDATE_ID);
        application.setStatus(ApplicationStatus.ACTIVE);
        when(applications.findByIdAndTenantId(applicationId, TENANT_ID)).thenReturn(Optional.of(application));

        var context = service.getInternalContext(applicationId);

        assertThat(context.tenantId()).isEqualTo(TENANT_ID);
        assertThat(context.candidateId()).isEqualTo(CANDIDATE_ID);
        assertThat(context.status()).isEqualTo(ApplicationStatus.ACTIVE);
        verifyNoInteractions(internalClient);
    }

    @Test
    void internalApplicationContextReturnsNotFoundOutsideTheEmployerTenant() {
        UUID applicationId = UUID.randomUUID();
        RequestContext.set(UUID.randomUUID(), TENANT_ID, "RECRUITER");
        when(applications.findByIdAndTenantId(applicationId, TENANT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getInternalContext(applicationId))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("not found in this tenant");
        verifyNoInteractions(internalClient);
    }

    @Test
    void candidateWithoutTenantGetsApplicationTenantFromJob() {
        RequestContext.set(CANDIDATE_ID, null, "CANDIDATE");
        PipelineStage firstStage = new PipelineStage(TENANT_ID, JOB_ID, "New", 1, false, null);
        firstStage.setId(UUID.randomUUID());

        when(idempotencyKeys.findById(CANDIDATE_ID + ":SUBMIT_APPLICATION:" + IDEMPOTENCY_KEY))
                .thenReturn(Optional.empty());
        when(internalClient.getJobStatus(JOB_NUMERIC_ID)).thenReturn(new InternalServiceClient.JobStatus(
                JOB_NUMERIC_ID, TENANT_ID, "PUBLISHED", UUID.randomUUID()));
        when(internalClient.getCv(CV_NUMERIC_ID, CANDIDATE_ID))
                .thenReturn(new InternalServiceClient.CvDetails(CV_NUMERIC_ID, CANDIDATE_ID));
        when(stages.findFirstByJobIdAndTenantIdOrderBySequenceOrder(JOB_ID, TENANT_ID))
                .thenReturn(Optional.of(firstStage));
        when(applications.saveAndFlush(any(Application.class))).thenAnswer(invocation -> {
            Application application = invocation.getArgument(0);
            application.setId(UUID.randomUUID());
            return application;
        });

        var response = service.submit(new SubmitApplicationRequest(JOB_NUMERIC_ID, CV_NUMERIC_ID, null), IDEMPOTENCY_KEY);

        assertThat(response.tenantId()).isEqualTo(TENANT_ID);
        assertThat(response.candidateId()).isEqualTo(CANDIDATE_ID);
        verify(idempotencyKeys).findById(CANDIDATE_ID + ":SUBMIT_APPLICATION:" + IDEMPOTENCY_KEY);
    }

    @Test
    void explainMatchUsesSubmittedPdfAndFindsItsExplicitSkills() {
        UUID recruiterId = UUID.randomUUID();
        RequestContext.set(recruiterId, TENANT_ID, "RECRUITER");
        Application application = new Application();
        application.setId(UUID.randomUUID());
        application.setJobId(JOB_ID);
        application.setTenantId(TENANT_ID);
        application.setCandidateId(CANDIDATE_ID);
        application.setCvId(CV_ID);
        var sections = java.util.List.of(new InternalServiceClient.ProfileSection("skills", "Kỹ năng", "Java, Kafka"));
        when(applications.findByIdAndTenantId(application.getId(), TENANT_ID)).thenReturn(Optional.of(application));
        when(internalClient.getJobDetails(JOB_NUMERIC_ID)).thenReturn(new InternalServiceClient.JobDetails(
                JOB_NUMERIC_ID, TENANT_ID, "Java Dev", "", "", java.util.List.of("Java", "Spring Boot"),
                "Java Dev. Java, Spring Boot", "JUNIOR"));
        when(internalClient.getCvMatchingProfile(CV_NUMERIC_ID)).thenReturn(
                new InternalServiceClient.CvMatchingProfile(CV_NUMERIC_ID, "OK", sections,
                        java.util.List.of("java", "Kafka"), 1.5, "Java, Kafka. Booking API with Spring Boot"));
        var jdMatch = new InternalServiceClient.JdMatch("skills", "Kỹ năng yêu cầu", "Java, Spring Boot", 0.81, false);
        when(internalClient.explain(org.mockito.ArgumentMatchers.eq("Java Dev. Java, Spring Boot"),
                org.mockito.ArgumentMatchers.eq(sections), argThat(parts -> parts != null
                        && parts.stream().map(InternalServiceClient.ProfileSection::key).toList()
                                .equals(java.util.List.of("title", "skills")))))
                .thenReturn(new InternalServiceClient.ExplainResult(0.8, 63.0, 2, "Relevant", java.util.List.of(
                        new InternalServiceClient.SectionContribution("skills", "Kỹ năng", "Java, Kafka", 20.0, 0.7,
                                false, false, jdMatch))));

        var result = service.explainMatch(JOB_ID, application.getId());

        assertThat(result.percentage()).isEqualTo(63.0);
        assertThat(result.sections()).extracting(InternalServiceClient.SectionContribution::contribution).containsExactly(20.0);
        assertThat(result.sections().get(0).jdMatch().text()).isEqualTo("Java, Spring Boot");
        assertThat(result.source()).isEqualTo("CV_PDF");
        // "Spring Boot" is only in an unscored section (projects): the skill check still reads the whole CV.
        assertThat(result.skills().matched()).containsExactly("Java", "Spring Boot");
        assertThat(result.skills().missing()).isEmpty();
        assertThat(result.seniority().fit()).isEqualTo("FIT");
    }

    private Application applicationWithCv(long cvId) {
        Application application = new Application();
        application.setId(UUID.randomUUID());
        application.setJobId(JOB_ID);
        application.setTenantId(TENANT_ID);
        application.setCandidateId(UUID.randomUUID());
        application.setCvId(new UUID(1L, cvId));
        PipelineStage stage = new PipelineStage(TENANT_ID, JOB_ID, "New", 1, false, null);
        stage.setId(UUID.randomUUID());
        application.setCurrentStage(stage);
        return application;
    }

    private static InternalServiceClient.CvMatchingProfile cv(long cvId, String text) {
        return new InternalServiceClient.CvMatchingProfile(cvId, "OK", java.util.List.of(
                new InternalServiceClient.ProfileSection("headline", "Chức danh trong CV", text)), java.util.List.of(), 0);
    }

    @Test
    void rankingScoresTheCvSubmittedWithEachApplicationAndListsUnscorableCvsLast() {
        RequestContext.set(UUID.randomUUID(), TENANT_ID, "RECRUITER");
        Application strong = applicationWithCv(11L);
        Application weak = applicationWithCv(12L);
        Application deletedCv = applicationWithCv(13L);
        Application scannedCv = applicationWithCv(14L);
        when(applications.findByJobIdAndTenantId(JOB_ID, TENANT_ID))
                .thenReturn(java.util.List.of(deletedCv, weak, scannedCv, strong));
        when(internalClient.getJobDetails(JOB_NUMERIC_ID)).thenReturn(new InternalServiceClient.JobDetails(
                JOB_NUMERIC_ID, TENANT_ID, "Java Dev", "", "", java.util.List.of("Java"), "Java Dev. Java", "JUNIOR"));
        when(internalClient.getCvMatchingProfile(11L)).thenReturn(cv(11L, "Java developer"));
        when(internalClient.getCvMatchingProfile(12L)).thenReturn(cv(12L, "Graphic designer"));
        when(internalClient.getCvMatchingProfile(13L)).thenReturn(null);
        when(internalClient.getCvMatchingProfile(14L)).thenReturn(new InternalServiceClient.CvMatchingProfile(
                14L, "UNREADABLE", java.util.List.of(), java.util.List.of(), 0));
        when(internalClient.match("Java developer", "Java Dev. Java"))
                .thenReturn(new InternalServiceClient.MatchResult(0.86, 78.0, 3, "Highly Relevant"));
        when(internalClient.match("Graphic designer", "Java Dev. Java"))
                .thenReturn(new InternalServiceClient.MatchResult(0.41, 16.0, 0, "Not Relevant"));

        var ranked = service.rankedApplications(JOB_ID);

        assertThat(ranked).extracting(r -> r.application().id())
                .containsExactly(strong.getId(), weak.getId(), deletedCv.getId(), scannedCv.getId());
        assertThat(ranked.get(0).percentage()).isEqualTo(78.0);
        assertThat(ranked).extracting(ApplicationService.RankedApplication::unscoredReason)
                .containsExactly(null, null, ApplicationService.UNSCORED_CV_MISSING, ApplicationService.UNSCORED_CV_UNREADABLE);
        assertThat(ranked.get(2).score()).isNull();
    }

    @Test
    void rankingUsesSubmittedPdfTextWhenSectionsAreUnreadable() {
        RequestContext.set(UUID.randomUUID(), TENANT_ID, "RECRUITER");
        Application application = applicationWithCv(15L);
        when(applications.findByJobIdAndTenantId(JOB_ID, TENANT_ID)).thenReturn(java.util.List.of(application));
        when(internalClient.getJobDetails(JOB_NUMERIC_ID)).thenReturn(new InternalServiceClient.JobDetails(
                JOB_NUMERIC_ID, TENANT_ID, "Java Dev", "", "", java.util.List.of(), "Java Dev", null));
        when(internalClient.getCvMatchingProfile(15L)).thenReturn(new InternalServiceClient.CvMatchingProfile(
                15L, "UNREADABLE", java.util.List.of(), java.util.List.of(), 0));
        when(internalClient.getCvMatchingText(15L, application.getCandidateId()))
                .thenReturn(new InternalServiceClient.CvMatchingText("Java developer", "READY"));
        when(internalClient.match("Java developer", "Java Dev"))
                .thenReturn(new InternalServiceClient.MatchResult(0.86, 78.0, 3, "Highly Relevant"));

        assertThat(service.rankedApplications(JOB_ID).get(0).percentage()).isEqualTo(78.0);
    }

    @Test
    void explainingAnUnreadableCvIsUnprocessable() {
        RequestContext.set(UUID.randomUUID(), TENANT_ID, "RECRUITER");
        Application application = applicationWithCv(14L);
        when(applications.findByIdAndTenantId(application.getId(), TENANT_ID)).thenReturn(Optional.of(application));
        when(internalClient.getJobDetails(JOB_NUMERIC_ID)).thenReturn(new InternalServiceClient.JobDetails(
                JOB_NUMERIC_ID, TENANT_ID, "Java Dev", "", "", java.util.List.of(), "Java Dev", null));
        when(internalClient.getCvMatchingProfile(14L)).thenReturn(new InternalServiceClient.CvMatchingProfile(
                14L, "UNREADABLE", java.util.List.of(), java.util.List.of(), 0));

        assertThatThrownBy(() -> service.explainMatch(JOB_ID, application.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(error -> ((ApiException) error).status())
                .isEqualTo(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    void explainMatchRejectsAnApplicationFromAnotherJob() {
        RequestContext.set(UUID.randomUUID(), TENANT_ID, "RECRUITER");
        Application application = new Application();
        application.setId(UUID.randomUUID());
        application.setJobId(new UUID(0L, 99L));
        application.setTenantId(TENANT_ID);
        when(applications.findByIdAndTenantId(application.getId(), TENANT_ID)).thenReturn(Optional.of(application));

        assertThatThrownBy(() -> service.explainMatch(JOB_ID, application.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(error -> ((ApiException) error).status())
                .isEqualTo(org.springframework.http.HttpStatus.NOT_FOUND);
    }

    @Test
    void candidateCannotExplainEmployerRanking() {
        RequestContext.set(CANDIDATE_ID, null, "CANDIDATE");

        assertThatThrownBy(() -> service.explainMatch(JOB_ID, UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("permission");
    }

    @Test
    void appliedJobIdsDecodeTheAtsJobUuidsToNumericIds() {
        when(applications.findJobIdsByCandidateId(CANDIDATE_ID))
                .thenReturn(java.util.List.of(new UUID(0L, 91004L), new UUID(0L, 91001L)));

        assertThat(service.candidateAppliedJobIds(CANDIDATE_ID)).containsExactly(91001L, 91004L);
    }

    @Test
    void candidateCannotOpenEmployerKanban() {
        RequestContext.set(CANDIDATE_ID, null, "CANDIDATE");

        assertThatThrownBy(() -> service.kanban(JOB_ID))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("permission");
    }

    @Test
    void hireInternalTransitionsStatusToHiredAndPublishesNotification() {
        UUID applicationId = UUID.randomUUID();
        UUID recruiterId = UUID.randomUUID();
        Application application = new Application();
        application.setId(applicationId);
        application.setTenantId(TENANT_ID);
        application.setJobId(JOB_ID);
        application.setCandidateId(CANDIDATE_ID);
        application.setCvId(CV_ID);
        application.setStatus(com.rms.ats.entity.ApplicationStatus.ACTIVE);

        PipelineStage hiredStage = new PipelineStage(TENANT_ID, JOB_ID, "Hired", 5, true, com.rms.ats.entity.ApplicationStatus.HIRED);
        hiredStage.setId(UUID.randomUUID());

        when(applications.findByIdAndTenantId(applicationId, TENANT_ID)).thenReturn(Optional.of(application));
        when(stages.findFirstByJobIdAndTenantIdAndTerminalStatus(JOB_ID, TENANT_ID, com.rms.ats.entity.ApplicationStatus.HIRED))
                .thenReturn(Optional.of(hiredStage));
        when(internalClient.getJobStatus(JOB_ID)).thenReturn(new InternalServiceClient.JobStatus(JOB_NUMERIC_ID, TENANT_ID, "PUBLISHED", recruiterId));

        var response = service.hireInternal(applicationId, TENANT_ID);

        assertThat(response.status()).isEqualTo(com.rms.ats.entity.ApplicationStatus.HIRED);
        assertThat(application.getStatus()).isEqualTo(com.rms.ats.entity.ApplicationStatus.HIRED);
        verify(history).save(any());
        verify(auditService).save(any());
        verify(notifications).publish(any());
    }

    @Test
    void hireInternalWithExplicitActorIdRecordsAdminInAuditLog() {
        UUID applicationId = UUID.randomUUID();
        UUID recruiterId = UUID.randomUUID();
        UUID hrAdminId = UUID.randomUUID();
        Application application = new Application();
        application.setId(applicationId);
        application.setTenantId(TENANT_ID);
        application.setJobId(JOB_ID);
        application.setCandidateId(CANDIDATE_ID);
        application.setCvId(CV_ID);
        application.setStatus(com.rms.ats.entity.ApplicationStatus.ACTIVE);

        PipelineStage hiredStage = new PipelineStage(TENANT_ID, JOB_ID, "Hired", 5, true, com.rms.ats.entity.ApplicationStatus.HIRED);
        hiredStage.setId(UUID.randomUUID());

        when(applications.findByIdAndTenantId(applicationId, TENANT_ID)).thenReturn(Optional.of(application));
        when(stages.findFirstByJobIdAndTenantIdAndTerminalStatus(JOB_ID, TENANT_ID, com.rms.ats.entity.ApplicationStatus.HIRED))
                .thenReturn(Optional.of(hiredStage));
        when(internalClient.getJobStatus(JOB_ID)).thenReturn(new InternalServiceClient.JobStatus(JOB_NUMERIC_ID, TENANT_ID, "PUBLISHED", recruiterId));

        var response = service.hireInternal(applicationId, TENANT_ID, hrAdminId);

        assertThat(response.status()).isEqualTo(com.rms.ats.entity.ApplicationStatus.HIRED);
        org.mockito.ArgumentCaptor<com.rms.ats.entity.AuditLog> auditCaptor =
                org.mockito.ArgumentCaptor.forClass(com.rms.ats.entity.AuditLog.class);
        verify(auditService).save(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getActorId()).isEqualTo(hrAdminId);
    }

    @Test
    void crossTenantAccessLogsAuditRecordAndReturns403() {
        UUID applicationId = UUID.randomUUID();
        UUID otherTenantId = UUID.fromString("99999999-9999-4000-8000-000000000099");
        UUID recruiterId = UUID.randomUUID();

        RequestContext.set(recruiterId, otherTenantId, "RECRUITER");

        Application application = new Application();
        application.setId(applicationId);
        application.setTenantId(TENANT_ID); // Different tenant

        when(applications.findOneById(applicationId)).thenReturn(Optional.of(application));

        assertThatThrownBy(() -> service.get(applicationId))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> {
                    ApiException ae = (ApiException) e;
                    assertThat(ae.status()).isEqualTo(org.springframework.http.HttpStatus.FORBIDDEN);
                    assertThat(ae.code()).isEqualTo("ERR_TENANT_MISMATCH");
                });

        verify(auditService).logCrossTenantAttempt(otherTenantId, recruiterId, applicationId);
    }

    @Test
    void submitBroadcastsNotificationsToAllTenantRecruiters() {
        RequestContext.set(CANDIDATE_ID, null, "CANDIDATE", "Candidate Jane");
        PipelineStage firstStage = new PipelineStage(TENANT_ID, JOB_ID, "New", 1, false, null);
        firstStage.setId(UUID.randomUUID());

        UUID recruiter1 = UUID.randomUUID();
        UUID recruiter2 = UUID.randomUUID();

        when(idempotencyKeys.findById(CANDIDATE_ID + ":SUBMIT_APPLICATION:" + IDEMPOTENCY_KEY))
                .thenReturn(Optional.empty());
        when(internalClient.getJobStatus(JOB_NUMERIC_ID)).thenReturn(new InternalServiceClient.JobStatus(
                JOB_NUMERIC_ID, TENANT_ID, "PUBLISHED", recruiter1, "Lập trình viên Java"));
        when(internalClient.getCv(CV_NUMERIC_ID, CANDIDATE_ID))
                .thenReturn(new InternalServiceClient.CvDetails(CV_NUMERIC_ID, CANDIDATE_ID,
                        "Nguyễn Thị Lan", "lan@example.com", "cv.pdf", null, true, "application/pdf"));
        when(internalClient.getTenantRecruiterIds(TENANT_ID))
                .thenReturn(java.util.List.of(recruiter1, recruiter2));
        when(stages.findFirstByJobIdAndTenantIdOrderBySequenceOrder(JOB_ID, TENANT_ID))
                .thenReturn(Optional.of(firstStage));
        when(applications.saveAndFlush(any(Application.class))).thenAnswer(invocation -> {
            Application application = invocation.getArgument(0);
            application.setId(UUID.randomUUID());
            return application;
        });

        service.submit(new SubmitApplicationRequest(JOB_NUMERIC_ID, CV_NUMERIC_ID, null), IDEMPOTENCY_KEY);

        verify(notifications, org.mockito.Mockito.times(2)).publish(any());
        verify(notifications, org.mockito.Mockito.times(2)).publish(argThat(event ->
                event.message().contains("Ứng viên Nguyễn Thị Lan đã ứng tuyển")
                        && event.message().contains("Lập trình viên Java")));
    }

    @Test
    void offerDeclinedNotifiesTheRecruiterResponsibleForTheJob() {
        UUID applicationId = UUID.randomUUID();
        UUID recruiterId = UUID.randomUUID();
        Application application = new Application();
        application.setId(applicationId);
        application.setTenantId(TENANT_ID);
        application.setCandidateId(CANDIDATE_ID);
        application.setCvId(new UUID(1L, CV_NUMERIC_ID));
        application.setJobId(JOB_ID);
        when(applications.findByIdAndTenantId(applicationId, TENANT_ID)).thenReturn(Optional.of(application));
        when(internalClient.getJobStatus(JOB_ID)).thenReturn(new InternalServiceClient.JobStatus(
                JOB_NUMERIC_ID, TENANT_ID, "PUBLISHED", recruiterId, "Lập trình viên Java"));
        when(internalClient.getCv(CV_NUMERIC_ID, CANDIDATE_ID)).thenReturn(new InternalServiceClient.CvDetails(
                CV_NUMERIC_ID, CANDIDATE_ID, "Nguyễn Thị Lan", null, null, null, true, "application/pdf"));

        service.handleOfferDeclined(applicationId, TENANT_ID);

        verify(notifications).publish(argThat(event -> recruiterId.equals(event.recipientUserId())
                && "OFFER_DECLINED".equals(event.actionType())
                && event.title().equals("Ứng viên đã từ chối lời mời nhận việc")
                && event.message().contains("Nguyễn Thị Lan")
                && event.message().contains("Lập trình viên Java")));
    }

    @Test
    void stageHistoryIncludesDenormalizedActorName() {
        UUID applicationId = UUID.randomUUID();
        UUID stage1 = UUID.randomUUID();
        UUID stage2 = UUID.randomUUID();
        UUID recruiterId = UUID.randomUUID();

        RequestContext.set(recruiterId, TENANT_ID, "RECRUITER", "Alice Recruiter");

        Application application = new Application();
        application.setId(applicationId);
        application.setTenantId(TENANT_ID);

        com.rms.ats.entity.ApplicationStageHistory hist = new com.rms.ats.entity.ApplicationStageHistory();
        hist.setId(UUID.randomUUID());
        hist.setApplication(application);
        hist.setFromStageId(stage1);
        hist.setToStageId(stage2);
        hist.setActorId(recruiterId);
        hist.setActorName("Alice Recruiter");
        hist.setReason("Moved to screening");

        PipelineStage p1 = new PipelineStage(TENANT_ID, JOB_ID, "New", 1, false, null);
        p1.setId(stage1);
        PipelineStage p2 = new PipelineStage(TENANT_ID, JOB_ID, "Screening", 2, false, null);
        p2.setId(stage2);

        when(applications.findOneById(applicationId)).thenReturn(Optional.of(application));
        when(history.findByApplicationIdOrderByCreatedAtAsc(applicationId)).thenReturn(java.util.List.of(hist));
        when(stages.findAllById(any())).thenReturn(java.util.List.of(p1, p2));

        var result = service.stageHistory(applicationId);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).actorName()).isEqualTo("Alice Recruiter");
    }

    @Test
    void validateInternalReturnsTrueOnlyWhenActiveAndOfferedStage() {
        UUID appId = UUID.randomUUID();
        Application app = new Application();
        app.setId(appId);
        app.setTenantId(TENANT_ID);
        app.setStatus(com.rms.ats.entity.ApplicationStatus.ACTIVE);
        PipelineStage offeredStage = new PipelineStage(TENANT_ID, JOB_ID, "Offered", 4, false, null);
        app.setCurrentStage(offeredStage);

        when(applications.findByIdAndTenantId(appId, TENANT_ID)).thenReturn(Optional.of(app));

        boolean valid = service.validateInternal(appId, TENANT_ID);
        assertThat(valid).isTrue();
    }

    @Test
    void validateInternalReturnsFalseWhenInScreeningStage() {
        UUID appId = UUID.randomUUID();
        Application app = new Application();
        app.setId(appId);
        app.setTenantId(TENANT_ID);
        app.setStatus(com.rms.ats.entity.ApplicationStatus.ACTIVE);
        PipelineStage screeningStage = new PipelineStage(TENANT_ID, JOB_ID, "Screening", 2, false, null);
        app.setCurrentStage(screeningStage);

        when(applications.findByIdAndTenantId(appId, TENANT_ID)).thenReturn(Optional.of(app));

        boolean valid = service.validateInternal(appId, TENANT_ID);
        assertThat(valid).isFalse();
    }

    @Test
    void testWithdrawPersistsReasonInStageHistoryAndAudit() {
        UUID appId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        RequestContext.set(candidateId, TENANT_ID, "CANDIDATE", "Jane Candidate");

        Application app = new Application();
        app.setId(appId);
        app.setTenantId(TENANT_ID);
        app.setCandidateId(candidateId);
        app.setJobId(JOB_ID);
        app.setCvId(CV_ID);
        app.setStatus(com.rms.ats.entity.ApplicationStatus.ACTIVE);
        PipelineStage stage = new PipelineStage(TENANT_ID, JOB_ID, "Screening", 2, false, null);
        stage.setId(UUID.randomUUID());
        app.setCurrentStage(stage);

        when(applications.findOneById(appId)).thenReturn(Optional.of(app));
        when(internalClient.getJobStatus(JOB_ID))
                .thenReturn(new com.rms.ats.client.InternalServiceClient.JobStatus(JOB_NUMERIC_ID, TENANT_ID, "PUBLISHED", UUID.randomUUID()));

        service.withdraw(appId, "Accepted another offer", "127.0.0.1", "Chrome");

        assertThat(app.getStatus()).isEqualTo(com.rms.ats.entity.ApplicationStatus.WITHDRAWN);
        verify(history).save(argThat(h -> "Accepted another offer".equals(h.getReason()) && candidateId.equals(h.getActorId())));
        verify(auditService).save(argThat(a -> "APPLICATION_WITHDRAWN".equals(a.getActionType()) && candidateId.equals(a.getActorId())));
    }

    @Test
    void testHandleOfferExpiredTransitionsToRejectedAndEmitsNotifications() {
        UUID appId = UUID.randomUUID();
        UUID offerId = UUID.randomUUID();
        UUID recruiterId = UUID.randomUUID();

        Application app = new Application();
        app.setId(appId);
        app.setTenantId(TENANT_ID);
        app.setJobId(JOB_ID);
        app.setCandidateId(CANDIDATE_ID);
        app.setStatus(com.rms.ats.entity.ApplicationStatus.ACTIVE);
        PipelineStage offeredStage = new PipelineStage(TENANT_ID, JOB_ID, "Offered", 4, false, null);
        offeredStage.setId(UUID.randomUUID());
        app.setCurrentStage(offeredStage);

        PipelineStage rejectedStage = new PipelineStage(TENANT_ID, JOB_ID, "Rejected", 6, true, com.rms.ats.entity.ApplicationStatus.REJECTED);
        rejectedStage.setId(UUID.randomUUID());

        when(applications.findByIdAndTenantId(appId, TENANT_ID)).thenReturn(Optional.of(app));
        when(stages.findFirstByJobIdAndTenantIdAndTerminalStatus(JOB_ID, TENANT_ID, com.rms.ats.entity.ApplicationStatus.REJECTED))
                .thenReturn(Optional.of(rejectedStage));
        when(internalClient.getTenantRecruiterIds(TENANT_ID)).thenReturn(java.util.List.of(recruiterId));
        when(internalClient.getJobStatus(JOB_ID)).thenReturn(new com.rms.ats.client.InternalServiceClient.JobStatus(JOB_NUMERIC_ID, TENANT_ID, "PUBLISHED", recruiterId));

        service.handleOfferExpired(offerId, appId, TENANT_ID);

        assertThat(app.getStatus()).isEqualTo(com.rms.ats.entity.ApplicationStatus.REJECTED);
        assertThat(app.getRejectionReason()).isEqualTo("Offer expired");
        assertThat(app.getCurrentStage()).isEqualTo(rejectedStage);

        verify(applications).save(app);
        verify(history).save(argThat(h -> "Offer expired".equals(h.getReason()) && rejectedStage.getId().equals(h.getToStageId())));
        verify(auditService).save(argThat(a -> "OFFER_EXPIRED".equals(a.getActionType())));
        verify(notifications).publish(argThat(n -> "OFFER_EXPIRED".equals(n.actionType()) && recruiterId.equals(n.recipientUserId())));
    }

    @Test
    void testHandleOfferExpiredIgnoresAlreadyTerminalApplication() {
        UUID appId = UUID.randomUUID();
        UUID offerId = UUID.randomUUID();

        Application app = new Application();
        app.setId(appId);
        app.setTenantId(TENANT_ID);
        app.setStatus(com.rms.ats.entity.ApplicationStatus.HIRED);

        when(applications.findByIdAndTenantId(appId, TENANT_ID)).thenReturn(Optional.of(app));

        service.handleOfferExpired(offerId, appId, TENANT_ID);

        assertThat(app.getStatus()).isEqualTo(com.rms.ats.entity.ApplicationStatus.HIRED);
        verify(applications, org.mockito.Mockito.never()).save(app);
    }
}
