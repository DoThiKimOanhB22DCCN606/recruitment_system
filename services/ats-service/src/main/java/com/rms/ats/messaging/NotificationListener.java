package com.rms.ats.messaging;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.context.ApplicationEventPublisher;

import com.rms.ats.entity.Notification;
import com.rms.ats.repository.NotificationRepository;
import com.rms.ats.service.NotificationStream.NotificationSaved;

import java.util.UUID;

@Component
public class NotificationListener {

    private final NotificationRepository repository;
    private final ApplicationEventPublisher events;

    public NotificationListener(NotificationRepository repository, ApplicationEventPublisher events) {
        this.repository = repository;
        this.events = events;
    }

    @Transactional
    @KafkaListener(topics = "${app.kafka.notification-topic}", groupId = "ats-notification-store")
    public void consume(NotificationEvent event) {
        Notification notification = new Notification();
        notification.setTenantId(event.tenantId());
        notification.setRecipientUserId(event.recipientUserId());
        notification.setActionType(event.actionType());
        notification.setEntityType(event.entityType());
        notification.setEntityId(event.entityId());
        notification.setTitle(event.title());
        notification.setMessage(event.message());
        repository.save(notification);
        events.publishEvent(new NotificationSaved(event.recipientUserId()));
    }

    @Transactional
    @RabbitListener(queues = RabbitMQConfig.COMPANY_REGISTRATION_QUEUE)
    public void consumeCompanyRegistration(CompanyRegistrationSubmittedEvent event) {
        consume(new NotificationEvent(null, event.recipientUserId(),
                "COMPANY_REGISTRATION_SUBMITTED", "COMPANY_REGISTRATION", event.registrationId(),
                "Doanh nghiệp mới chờ duyệt",
                event.companyName() + " (" + event.applicantEmail() + ") đã xác minh email và đang chờ duyệt."));
    }

    @Transactional
    @RabbitListener(queues = RabbitMQConfig.JOB_APPROVAL_OUTCOME_QUEUE)
    public void consumeJobApprovalOutcome(JobApprovalOutcomeEvent event) {
        if (event.recruiterId() == null) return;

        String job = event.title() == null || event.title().isBlank() ? "của bạn" : "“" + event.title() + "”";
        UUID entityId = new UUID(0L, event.jobId());
        switch (event.status()) {
            case "APPROVED" -> consume(new NotificationEvent(event.tenantId(), event.recruiterId(),
                    "JOB_APPROVAL_APPROVED", "JOB", entityId, "Tin tuyển dụng đã được duyệt",
                    "Tin tuyển dụng " + job + " đã được duyệt và đăng."));
            case "REJECTED" -> {
                String reason = event.note() == null || event.note().isBlank()
                        ? "" : " Lý do: " + event.note().trim();
                consume(new NotificationEvent(event.tenantId(), event.recruiterId(),
                        "JOB_APPROVAL_REJECTED", "JOB", entityId, "Tin tuyển dụng được trả về bản nháp",
                        "Tin tuyển dụng " + job + " chưa được duyệt và đã được trả về bản nháp." + reason));
            }
            default -> { }
        }
    }

    public record JobApprovalOutcomeEvent(long jobId, UUID tenantId, UUID recruiterId, String status,
                                          String title, String note) {}
}
