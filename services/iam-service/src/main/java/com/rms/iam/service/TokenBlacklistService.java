package com.rms.iam.service;

import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class TokenBlacklistService {

    // Logout/revocation takes effect for refresh tokens; access JWTs expire naturally.
    public void blacklistUser(UUID userId, long expirationSeconds) {
    }

    public void blacklistTenant(UUID tenantId, long expirationSeconds) {
    }
}
