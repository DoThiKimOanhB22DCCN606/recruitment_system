package com.rms.iam.service;

import com.rms.iam.entity.CompanyApprovalEmail;
import com.rms.iam.repository.CompanyApprovalEmailRepository;
import com.rms.iam.scheduler.CompanyApprovalEmailScheduler;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CompanyApprovalEmailTest {
    @Test
    void approvedApplicantReceivesLoginInstructions() {
        JavaMailSender sender = mock(JavaMailSender.class);
        CompanyApprovalEmailService service = new CompanyApprovalEmailService(
                sender, "verified@example.com");

        service.sendCompanyApproval("hr@example.com", "Example Co");

        org.mockito.ArgumentCaptor<SimpleMailMessage> captor =
                org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(captor.capture());
        assertArrayEquals(new String[]{"hr@example.com"}, captor.getValue().getTo());
        assertEquals("Recruitment System <verified@example.com>", captor.getValue().getFrom());
        assertTrue(captor.getValue().getText().contains("Example Co"));
        assertTrue(captor.getValue().getText().contains(
                "Bạn có thể đăng nhập lại bằng email và mật khẩu đã đăng ký."));
    }

    @Test
    void rejectedApplicantReceivesQueuedReasonWithoutWebsiteLink() {
        JavaMailSender sender = mock(JavaMailSender.class);
        CompanyApprovalEmailService service = new CompanyApprovalEmailService(sender, "verified@example.com");
        CompanyApprovalEmailRepository repository = mock(CompanyApprovalEmailRepository.class);
        CompanyApprovalEmail email = new CompanyApprovalEmail();
        email.setRecipientEmail("hr@example.com");
        email.setCompanyName("Example Co");
        email.setRejected(true);
        email.setRejectionReason("Mã số thuế không khớp.");
        when(repository.findTop20BySentAtIsNullOrderByCreatedAtAsc()).thenReturn(List.of(email));

        new CompanyApprovalEmailScheduler(repository, service).sendPendingEmails();

        org.mockito.ArgumentCaptor<SimpleMailMessage> captor =
                org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(captor.capture());
        assertEquals("Recruitment System <verified@example.com>", captor.getValue().getFrom());
        String body = captor.getValue().getText();
        assertTrue(body.contains("Lý do từ chối: Mã số thuế không khớp."));
        assertTrue(body.contains("Bạn có thể cập nhật thông tin và đăng ký lại bằng địa chỉ email này."));
        assertFalse(body.contains("http"));
        assertNotNull(email.getSentAt());
        verify(repository).save(email);
    }

    @Test
    void failedDeliveryStaysPendingForRetry() {
        CompanyApprovalEmailRepository repository = mock(CompanyApprovalEmailRepository.class);
        CompanyApprovalEmailService emailService = mock(CompanyApprovalEmailService.class);
        CompanyApprovalEmail email = new CompanyApprovalEmail();
        email.setUserId(UUID.randomUUID());
        email.setRecipientEmail("hr@example.com");
        email.setCompanyName("Example Co");
        when(repository.findTop20BySentAtIsNullOrderByCreatedAtAsc()).thenReturn(List.of(email));
        doThrow(new IllegalStateException("SMTP unavailable"))
                .when(emailService).sendCompanyApproval(any(), any());

        new CompanyApprovalEmailScheduler(repository, emailService).sendPendingEmails();

        assertNull(email.getSentAt());
        assertEquals(1, email.getAttemptCount());
        verify(repository).save(email);
    }
}
