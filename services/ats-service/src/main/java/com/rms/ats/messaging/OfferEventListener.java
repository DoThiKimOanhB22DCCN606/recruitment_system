package com.rms.ats.messaging;

import com.rms.ats.service.ApplicationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class OfferEventListener {

    private final ApplicationService applicationService;

    public record OfferExpiredEvent(
            UUID offerId,
            UUID applicationId,
            UUID tenantId
    ) {}

    public record OfferStatusChangedEvent(
            UUID offerId,
            UUID applicationId,
            UUID tenantId,
            String oldStatus,
            String newStatus
    ) {}

    @RabbitListener(queues = RabbitMQConfig.ATS_OFFER_EXPIRED_QUEUE)
    public void onOfferExpired(OfferExpiredEvent event) {
        if (event == null || event.applicationId() == null) {
            return;
        }
        log.info("Received OfferExpiredEvent for offerId={}, applicationId={}, tenantId={}",
                event.offerId(), event.applicationId(), event.tenantId());
        applicationService.handleOfferExpired(event.offerId(), event.applicationId(), event.tenantId());
    }

    @RabbitListener(queues = RabbitMQConfig.ATS_OFFER_STATUS_CHANGED_QUEUE)
    public void onOfferStatusChanged(OfferStatusChangedEvent event) {
        if (event == null || event.applicationId() == null || event.tenantId() == null
                || !"DECLINED".equals(event.newStatus())) {
            return;
        }
        log.info("Received declined offer status for offerId={}, applicationId={}, tenantId={}",
                event.offerId(), event.applicationId(), event.tenantId());
        applicationService.handleOfferDeclined(event.applicationId(), event.tenantId());
    }
}
