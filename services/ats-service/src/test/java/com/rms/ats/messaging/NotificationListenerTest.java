package com.rms.ats.messaging;

import com.rms.ats.entity.Notification;
import com.rms.ats.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.mockito.ArgumentCaptor;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;

class NotificationListenerTest {
    @Test
    void repeatedStageChangesEachCreateANotification() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationListener listener = new NotificationListener(repository, mock(ApplicationEventPublisher.class));
        UUID tenantId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID applicationId = UUID.randomUUID();

        listener.consume(new NotificationEvent(tenantId, candidateId,
                "APPLICATION_STAGE_CHANGED", "APPLICATION", applicationId,
                "Application updated", "Your application moved to Screening"));
        listener.consume(new NotificationEvent(tenantId, candidateId,
                "APPLICATION_STAGE_CHANGED", "APPLICATION", applicationId,
                "Application updated", "Your application moved to Interviewing"));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(repository, times(2)).save(captor.capture());
        assertEquals("Your application moved to Screening", captor.getAllValues().get(0).getMessage());
        assertEquals("Your application moved to Interviewing", captor.getAllValues().get(1).getMessage());
    }

    @Test
    void jobDecisionsNotifyTheRecruiterWithTitleAndRejectionReason() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationListener listener = new NotificationListener(repository, mock(ApplicationEventPublisher.class));
        UUID tenantId = UUID.randomUUID();
        UUID recruiterId = UUID.randomUUID();

        listener.consumeJobApprovalOutcome(new NotificationListener.JobApprovalOutcomeEvent(
                42L, tenantId, recruiterId, "APPROVED", "Lập trình viên Java", "Approved"));
        listener.consumeJobApprovalOutcome(new NotificationListener.JobApprovalOutcomeEvent(
                42L, tenantId, recruiterId, "REJECTED", "Lập trình viên Java", "Bổ sung yêu cầu kinh nghiệm."));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(repository, times(2)).save(captor.capture());
        Notification approved = captor.getAllValues().get(0);
        Notification rejected = captor.getAllValues().get(1);
        assertEquals(recruiterId, approved.getRecipientUserId());
        assertEquals(tenantId, rejected.getTenantId());
        assertEquals(new UUID(0L, 42L), rejected.getEntityId());
        assertEquals("Tin tuyển dụng “Lập trình viên Java” đã được duyệt và đăng.", approved.getMessage());
        assertEquals("Tin tuyển dụng “Lập trình viên Java” chưa được duyệt và đã được trả về bản nháp."
                + " Lý do: Bổ sung yêu cầu kinh nghiệm.", rejected.getMessage());
    }
}
