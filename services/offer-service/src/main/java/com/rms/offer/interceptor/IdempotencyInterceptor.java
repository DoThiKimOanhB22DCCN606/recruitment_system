package com.rms.offer.interceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class IdempotencyInterceptor implements HandlerInterceptor {

    private static final long TTL_MILLIS = Duration.ofHours(24).toMillis();
    private final ConcurrentHashMap<String, Long> seenKeys = new ConcurrentHashMap<>();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!"POST".equalsIgnoreCase(request.getMethod())) return true;

        String idempotencyKey = request.getHeader("Idempotency-Key");
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing Idempotency-Key header");
            return false;
        }

        String tenantId = request.getHeader("X-Tenant-Id");
        String userId = request.getHeader("X-User-Id");
        String key = (tenantId != null ? tenantId : "global") + ":"
                + (userId != null ? userId : "anon") + ":" + idempotencyKey;
        long now = Instant.now().toEpochMilli();
        long expiresAt = now + TTL_MILLIS;
        boolean[] accepted = {false};
        seenKeys.compute(key, (ignored, previous) -> {
            if (previous == null || previous <= now) {
                accepted[0] = true;
                return expiresAt;
            }
            return previous;
        });
        if (!accepted[0]) {
            response.sendError(HttpServletResponse.SC_CONFLICT, "Duplicate request");
            return false;
        }
        if (seenKeys.size() > 10000) seenKeys.entrySet().removeIf(entry -> entry.getValue() <= now);
        return true;
    }
}
