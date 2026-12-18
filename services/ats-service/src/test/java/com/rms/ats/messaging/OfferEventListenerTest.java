package com.rms.ats.messaging;

import com.rms.ats.service.ApplicationService;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class OfferEventListenerTest {

    @Test
    void declinedOfferStatusIsForwardedToAts() {
        ApplicationService service = mock(ApplicationService.class);
        OfferEventListener listener = new OfferEventListener(service);
        UUID applicationId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();

        listener.onOfferStatusChanged(new OfferEventListener.OfferStatusChangedEvent(
                UUID.randomUUID(), applicationId, tenantId, "SENT", "DECLINED"));

        verify(service).handleOfferDeclined(applicationId, tenantId);
    }

    @Test
    void unrelatedOfferStatusChangesDoNotCreateDeclinedNotifications() {
        ApplicationService service = mock(ApplicationService.class);
        OfferEventListener listener = new OfferEventListener(service);

        listener.onOfferStatusChanged(new OfferEventListener.OfferStatusChangedEvent(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "DRAFT", "SENT"));
        listener.onOfferStatusChanged(new OfferEventListener.OfferStatusChangedEvent(
                UUID.randomUUID(), null, UUID.randomUUID(), "SENT", "DECLINED"));

        verifyNoInteractions(service);
    }
}
