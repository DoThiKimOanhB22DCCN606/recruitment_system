package com.rms.gateway.service;

import org.junit.jupiter.api.Test;
import reactor.test.StepVerifier;

import java.util.UUID;

class BlacklistCheckServiceTest {

    @Test
    void accessTokensAreNotBlacklistedWithoutSharedStorage() {
        BlacklistCheckService service = new BlacklistCheckService();

        StepVerifier.create(service.isBlacklisted(UUID.randomUUID(), UUID.randomUUID()))
                .expectNext(false)
                .verifyComplete();
    }
}
