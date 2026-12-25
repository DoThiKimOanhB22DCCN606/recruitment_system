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
    void candidateRequestsNewSlotsAndEmployerResponds() {
        UUID tenant = UUID.randomUUID();
        UUID creator = UUID.randomUUID();
        UUID candidate = UUID.randomUUID();
        Interview item = new Interview();
        item.setId(UUID.randomUUID());
        item.setApplicationId(UUID.randomUUID());
        when(internalClient.getApplication(item.getApplicationId(), tenant)).thenReturn(
                new InternalServiceClient.ApplicationDetails(item.getApplicationId(), tenant, 7L, candidate,
                        1L, null, "ACTIVE", null, null, "An Nguyen", null));
        when(internalClient.getJobDetails(7L)).thenReturn(
                new InternalServiceClient.JobDetails(7L, 7L, tenant, creator, "Java Dev", "PUBLISHED", true));
        item.setCreatedBy(creator);
        item.setTenantId(tenant);
        item.setCandidateId(candidate);
        item.setScheduledDate(LocalDate.now().plusDays(2));
        item.setStartTime(LocalTime.NOON);
        item.getParticipantIds().add(creator);
        when(repository.findForUpdate(item.getId())).thenReturn(Optional.of(item));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        RequestContext.set(candidate, null, "CANDIDATE");
        assertThatThrownBy(() -> service.candidateReply(item.getId(), "  ", item.getUpdatedAt(), false))
                .hasMessageContaining("mô tả");
        var reply = service.candidateReply(item.getId(), "  Chiều thứ ba  ", item.getUpdatedAt(), false);
        assertThat(reply.status()).isEqualTo(InterviewStatus.RESCHEDULE_REQUESTED);
        assertThat(reply.candidateMessage()).isEqualTo("Chiều thứ ba");
        verify(notifications).publish(argThat(event -> creator.equals(event.recipientUserId())
                && event.message().contains("An Nguyen") && event.message().contains("Java Dev")
                && event.message().contains("Chiều thứ ba")));
        RequestContext.set(creator, tenant, "HR_ADMIN");
        var slot = new TimeSlotRequest(LocalDate.now().plusDays(5), LocalTime.NOON, LocalTime.of(13, 0));
        var updated = service.update(item.getId(), new UpdateInterviewRequest(null, null, null, null,
                null, null, null, null, null, null, List.of(slot), reply.updatedAt()));
        assertThat(updated.status()).isEqualTo(InterviewStatus.AWAITING_CANDIDATE_SELECTION);
        assertThat(updated.scheduledDate()).isNull();
        RequestContext.set(candidate, null, "CANDIDATE");
        assertThatThrownBy(() -> service.candidateReply(item.getId(), "  ", updated.updatedAt(), true))
                .hasMessageContaining("l\u00fd do");
        var declined = service.candidateReply(item.getId(), "Unavailable", updated.updatedAt(), true);
        assertThat(declined.status()).isEqualTo(InterviewStatus.DECLINED);
        assertThatThrownBy(() -> service.selectTimeSlot(item.getId(), 0, declined.updatedAt()))
                .hasMessageContaining("ngừng nhận");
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

    private static Interview confirmedInterview(UUID tenantId, UUID interviewerId, LocalDate date, LocalTime start) {
        Interview interview = new Interview();
        interview.setId(UUID.randomUUID());
        interview.setTenantId(tenantId);
        interview.setCandidateId(UUID.randomUUID());
        interview.setScheduledDate(date);
        interview.setStartTime(start);
        interview.setDurationMinutes(60);
        interview.setStatus(InterviewStatus.SCHEDULED);
        interview.getParticipantIds().add(interviewerId);
        return interview;
    }

    @Test
    void cannotProposeSlotWhenInterviewerIsAlreadyBooked() {
        UUID recruiterId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID applicationId = UUID.randomUUID();
        LocalDate date = LocalDate.now().plusDays(3);
        RequestContext.set(recruiterId, tenantId, "RECRUITER");
        var slot = new TimeSlotRequest(date, LocalTime.of(8, 0), LocalTime.of(10, 0));
        var request = new CreateInterviewRequest(
                applicationId, null, null, 60, InterviewType.TECHNICAL, "https://meet.example.test",
                null, Set.of(), null, null, null, List.of(), List.of(slot));
        when(internalClient.getApplicationContext(applicationId))
                .thenReturn(new InternalServiceClient.ApplicationContext(tenantId, UUID.randomUUID(), "ACTIVE"));
        when(internalClient.getUser(recruiterId, tenantId))
                .thenReturn(new InternalServiceClient.UserDetails(recruiterId, tenantId, "RECRUITER"));
        when(repository.findInterviewerConflicts(Set.of(recruiterId), InterviewStatus.SCHEDULED.name(),
                date.minusDays(1), date))
                .thenReturn(List.of(confirmedInterview(tenantId, recruiterId, date, LocalTime.of(9, 0))));

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Người phỏng vấn đã có lịch phỏng vấn khác");
        verify(repository, never()).save(any());
    }

    @Test
    void cannotProposeSlotWhenCandidateIsBusyAndMessageStaysNeutral() {
        UUID recruiterId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID applicationId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        LocalDate date = LocalDate.now().plusDays(3);
        RequestContext.set(recruiterId, tenantId, "RECRUITER");
        var slot = new TimeSlotRequest(date, LocalTime.of(8, 0), LocalTime.of(10, 0));
        var request = new CreateInterviewRequest(
                applicationId, null, null, 60, InterviewType.TECHNICAL, "https://meet.example.test",
                null, Set.of(), null, null, null, List.of(), List.of(slot));
        when(internalClient.getApplicationContext(applicationId))
                .thenReturn(new InternalServiceClient.ApplicationContext(tenantId, candidateId, "ACTIVE"));
        when(internalClient.getUser(recruiterId, tenantId))
                .thenReturn(new InternalServiceClient.UserDetails(recruiterId, tenantId, "RECRUITER"));
        // The clashing interview belongs to another company: HR must learn nothing about it.
        Interview otherCompany = confirmedInterview(UUID.randomUUID(), UUID.randomUUID(), date, LocalTime.of(9, 0));
        otherCompany.setCandidateId(candidateId);
        when(repository.findPotentialConflicts(candidateId, InterviewStatus.SCHEDULED.name(),
                date.minusDays(1), date)).thenReturn(List.of(otherCompany));

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(ApiException.class)
                .hasMessage("Ứng viên đã có lịch bận trong khung giờ 08:00 ngày "
                        + date.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                        + " - 10:00. Vui lòng chọn khung giờ khác.");
        verify(repository, never()).save(any());
        verify(notifications, never()).publish(any());
    }

    @Test
    void candidateCannotConfirmSlotAlreadyTakenByInterviewer() {
        UUID tenantId = UUID.randomUUID();
        UUID interviewerId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID interviewId = UUID.randomUUID();
        LocalDate date = LocalDate.now().plusDays(3);

        Interview pending = new Interview();
        pending.setId(interviewId);
        pending.setTenantId(tenantId);
        pending.setCandidateId(candidateId);
        pending.setStatus(InterviewStatus.AWAITING_CANDIDATE_SELECTION);
        pending.getParticipantIds().add(interviewerId);
        pending.getTimeSlots().add(new InterviewTimeSlot(date, LocalTime.of(8, 0), LocalTime.of(10, 0)));

        RequestContext.set(candidateId, null, "CANDIDATE");
        when(repository.findForUpdate(interviewId)).thenReturn(Optional.of(pending));
        when(repository.findInterviewerConflicts(Set.of(interviewerId), InterviewStatus.SCHEDULED.name(),
                date.minusDays(1), date))
                .thenReturn(List.of(confirmedInterview(tenantId, interviewerId, date, LocalTime.of(8, 0))));

        assertThatThrownBy(() -> service.selectTimeSlot(interviewId, 0, pending.getUpdatedAt()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("vừa được người phỏng vấn dùng cho một lịch khác");
        assertThat(pending.getStatus()).isEqualTo(InterviewStatus.AWAITING_CANDIDATE_SELECTION);
        verify(repository, never()).save(pending);
    }
}
