package com.rms.interview.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.rms.interview.exception.ApiExceptionHandler.ApiException;
import com.rms.interview.dto.InterviewDtos.CreateInterviewRequest;
import com.rms.interview.dto.InterviewDtos.TimeSlotRequest;
import com.rms.interview.dto.InterviewDtos.UpdateInterviewRequest;
import com.rms.interview.entity.Interview;
import com.rms.interview.config.RequestContext;
import com.rms.interview.entity.InterviewType;
import com.rms.interview.entity.InterviewStatus;
import com.rms.interview.entity.InterviewTimeSlot;
import com.rms.interview.client.InternalServiceClient;
import com.rms.interview.messaging.NotificationPublisher;
import com.rms.interview.repository.InterviewRepository;

@ExtendWith(MockitoExtension.class)
class InterviewServiceTest {

    @Mock private InterviewRepository repository;
    @Mock private InternalServiceClient internalClient;
    @Mock private NotificationPublisher notifications;
    @Mock private JdbcTemplate jdbcTemplate;
    @InjectMocks private InterviewService service;

    @AfterEach
    void clearContext() {
        RequestContext.clear();
    }

    @Test
    void proposingSlotsUsesTheApplicationContextAndNotifiesTheCandidate() {
        UUID recruiterId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID applicationId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        RequestContext.set(recruiterId, tenantId, "RECRUITER");
        var slot = new TimeSlotRequest(LocalDate.now().plusDays(3), LocalTime.NOON, LocalTime.of(13, 0));
        var request = new CreateInterviewRequest(
                applicationId, null, null, 60, InterviewType.TECHNICAL, "https://meet.example.test",
                null, Set.of(), null, null, null, List.of(), List.of(slot));
        when(internalClient.getApplicationContext(applicationId))
                .thenReturn(new InternalServiceClient.ApplicationContext(tenantId, candidateId, "ACTIVE"));
        when(internalClient.getUser(recruiterId, tenantId))
                .thenReturn(new InternalServiceClient.UserDetails(recruiterId, tenantId, "RECRUITER"));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var interview = service.create(request);

        assertThat(interview.candidateId()).isEqualTo(candidateId);
        assertThat(interview.status()).isEqualTo(InterviewStatus.AWAITING_CANDIDATE_SELECTION);
        verify(internalClient, never()).getApplication(applicationId);
        verify(notifications).publish(argThat(event ->
                candidateId.equals(event.recipientUserId()) && "INTERVIEW_SLOTS_PROPOSED".equals(event.actionType())));
    }

    @Test
    void candidateCannotCreateInterview() {
        RequestContext.set(UUID.randomUUID(), null, "CANDIDATE");
        CreateInterviewRequest request = new CreateInterviewRequest(
                UUID.randomUUID(), LocalDate.now().plusDays(1), LocalTime.NOON, 60,
                InterviewType.TECHNICAL, "https://meet.example.test", null,
                Set.of(UUID.randomUUID()));

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Chỉ nhà tuyển dụng hoặc quản trị viên nhân sự");
    }

    @Test
    void editingPendingInterviewReplacesSlotsAndNotifiesCandidate() {
        UUID tenantId = UUID.randomUUID();
        UUID recruiterId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID interviewId = UUID.randomUUID();
        RequestContext.set(recruiterId, tenantId, "RECRUITER");
        var existing = new Interview();
        existing.setId(interviewId);
        existing.setTenantId(tenantId);
        existing.setCandidateId(candidateId);
        existing.setStatus(InterviewStatus.AWAITING_CANDIDATE_SELECTION);
        var updatedSlot = new TimeSlotRequest(LocalDate.now().plusDays(4), LocalTime.NOON, LocalTime.of(13, 0));
        var request = new UpdateInterviewRequest(null, null, null, InterviewType.HR, null, null, null,
                null, "https://meet.example.test", "Phòng họp A", List.of(updatedSlot), existing.getUpdatedAt());
        when(repository.findForUpdate(interviewId)).thenReturn(Optional.of(existing));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var updated = service.update(interviewId, request);

        assertThat(updated.status()).isEqualTo(InterviewStatus.AWAITING_CANDIDATE_SELECTION);
        assertThat(updated.interviewType()).isEqualTo(InterviewType.HR);
        assertThat(updated.meetingUrl()).isEqualTo("https://meet.example.test");
        assertThat(updated.location()).isEqualTo("Phòng họp A");
        assertThat(updated.timeSlots()).hasSize(1);
        assertThat(updated.timeSlots().get(0).date()).isEqualTo(updatedSlot.date());
        verify(notifications).publish(argThat(event -> candidateId.equals(event.recipientUserId())
                && "INTERVIEW_SLOTS_PROPOSED".equals(event.actionType())));

        RequestContext.set(candidateId, null, "CANDIDATE");
        assertThatThrownBy(() -> service.selectTimeSlot(interviewId, 0, Instant.EPOCH))
                .isInstanceOf(ApiException.class).hasMessageContaining("Lịch phỏng vấn đã thay đổi");
    }

    @Test
    void candidateCannotConfirmOverlappingInterviewFromAnotherCompany() {
        UUID candidateId = UUID.randomUUID();
        UUID firstCompanyId = UUID.randomUUID();
        UUID secondCompanyId = UUID.randomUUID();
        UUID firstInterviewId = UUID.randomUUID();
        UUID secondInterviewId = UUID.randomUUID();
        LocalDate date = LocalDate.now().plusDays(3);
        LocalTime startsAt = LocalTime.of(9, 0);

        Interview firstCompanyInterview = new Interview();
        firstCompanyInterview.setId(firstInterviewId);
        firstCompanyInterview.setTenantId(firstCompanyId);
        firstCompanyInterview.setCandidateId(candidateId);
        firstCompanyInterview.setScheduledDate(date);
        firstCompanyInterview.setStartTime(startsAt);
        firstCompanyInterview.setDurationMinutes(60);
        firstCompanyInterview.setStatus(InterviewStatus.SCHEDULED);

        Interview secondCompanyInterview = new Interview();
        secondCompanyInterview.setId(secondInterviewId);
        secondCompanyInterview.setTenantId(secondCompanyId);
        secondCompanyInterview.setCandidateId(candidateId);
        secondCompanyInterview.setStatus(InterviewStatus.AWAITING_CANDIDATE_SELECTION);
        secondCompanyInterview.getTimeSlots().add(
                new InterviewTimeSlot(date, LocalTime.of(9, 30), LocalTime.of(10, 30)));

        RequestContext.set(candidateId, null, "CANDIDATE");
        when(repository.findForUpdate(secondInterviewId)).thenReturn(Optional.of(secondCompanyInterview));
        when(repository.findPotentialConflicts(candidateId, InterviewStatus.SCHEDULED.name(),
                date.minusDays(1), date)).thenReturn(List.of(firstCompanyInterview));

        assertThatThrownBy(() -> service.selectTimeSlot(
                secondInterviewId, 0, secondCompanyInterview.getUpdatedAt()))
                .isInstanceOf(ApiException.class)
                .hasMessage("Khung giờ này trùng với một lịch phỏng vấn khác của bạn. Vui lòng chọn khung giờ khác.");

        assertThat(secondCompanyInterview.getStatus()).isEqualTo(InterviewStatus.AWAITING_CANDIDATE_SELECTION);
        assertThat(secondCompanyInterview.getScheduledDate()).isNull();
        verify(repository, never()).save(secondCompanyInterview);
        verify(notifications).publish(argThat(event ->
                candidateId.equals(event.recipientUserId())
                        && "INTERVIEW_SLOT_CONFLICT".equals(event.actionType())
                        && event.message().contains("trùng với một lịch phỏng vấn khác")));
    }
}
