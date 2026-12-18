package com.rms.company.messaging;

import com.rms.company.service.CompanyService;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class UserCreatedEventListener {

    private final CompanyService companyService;

    public record UserCreatedEvent(
            String eventType,
            UUID userId,
            String email,
            String role,
            UUID tenantId,
            String correlationId,
            Instant occurredAt,
            String fullName
    ) {
        public UserCreatedEvent(String eventType, UUID userId, String email, String role,
                                UUID tenantId, String correlationId, Instant occurredAt) {
            this(eventType, userId, email, role, tenantId, correlationId, occurredAt, null);
        }
    }

    @RabbitListener(queues = RabbitMQConfig.COMPANY_USER_CREATED_QUEUE)
    public void onUserCreated(UserCreatedEvent event) {
        if (event == null || event.userId() == null || event.tenantId() == null) {
            return;
        }

        if (event.role() == null || (!event.role().equalsIgnoreCase("HR_ADMIN") && !event.role().equalsIgnoreCase("RECRUITER") && !event.role().equalsIgnoreCase("ROLE_HR_ADMIN") && !event.role().equalsIgnoreCase("ROLE_RECRUITER"))) {
            return;
        }

        companyService.initializeProfile(event.tenantId(), event.userId(), event.email());
    }
}
