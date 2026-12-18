package com.rms.offer.service;

import com.rms.common.exception.RmsException;
import com.rms.offer.client.OfferEmailContextClient.Context;
import com.rms.offer.entity.Offer;
import java.math.BigDecimal;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import static org.junit.jupiter.api.Assertions.*;

class OfferEmailServiceTest {
    private MimeMessage message;
    private final JavaMailSenderImpl smtp = new JavaMailSenderImpl() {
        @Override
        protected void doSend(MimeMessage[] messages, Object[] originals) {
            assertEquals(1, messages.length);
            message = messages[0];
        }
    };
    private final OfferEmailService service = new OfferEmailService(smtp, "rms@example.org");

    @ParameterizedTest
    @ValueSource(strings = {"Công ty TNHH ABC", "Demo Technology Group", "Công ty A, B & C"})
    void sendsFromSystemWithEmployerName(String company) throws Exception {
        Offer offer = new Offer();
        offer.setProposedSalary(BigDecimal.TEN);
        service.send(offer, new Context("An", "an@example.org", "Java", company));
        message.saveChanges();
        assertEquals(1, message.getFrom().length);
        InternetAddress from = (InternetAddress) message.getFrom()[0];
        assertEquals("rms@example.org", from.getAddress());
        assertEquals(company, from.getPersonal());
        assertEquals("rms@example.org", message.getReplyTo()[0].toString());
        assertEquals(1, message.getAllRecipients().length);
        assertEquals("an@example.org", message.getAllRecipients()[0].toString());
    }

    @Test
    void rejectsMissingSenderAndInvalidRecipientBeforeSending() {
        assertThrows(RmsException.class, () -> new OfferEmailService(smtp, "").send(new Offer(),
                new Context("An", "an@example.org", "Java", "ABC")));
        assertThrows(RmsException.class, () -> service.send(new Offer(),
                new Context("An", "invalid", "Java", "ABC")));
        assertNull(message);
    }
}
