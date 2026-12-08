package com.rms.gateway.service;

import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.UUID;

@Service
public class BlacklistCheckService {

    /** Refresh tokens are persisted and revocable in IAM; access JWTs expire naturally. */
    public Mono<Boolean> isBlacklisted(UUID userId, UUID tenantId) {
        return Mono.just(false);
    }
}
