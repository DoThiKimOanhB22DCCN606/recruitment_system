package com.rms.offer.controller;

import com.rms.offer.dto.OfferRequest;
import com.rms.offer.entity.Offer;
import com.rms.offer.service.OfferService;
import com.rms.common.exception.RmsException;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/offers")
public class OfferController {

    private final OfferService offerService;

    @ExceptionHandler(RmsException.class)
    public ResponseEntity<Map<String, String>> handleOfferError(RmsException ex) {
        HttpStatus status = switch (ex.getErrorCode()) {
            case ERR_SERVICE_UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            case ERR_OFFER_ALREADY_EXISTS -> HttpStatus.CONFLICT;
            default -> HttpStatus.BAD_REQUEST;
        };
        return ResponseEntity.status(status).body(Map.of("message", ex.getMessage(), "code", ex.getErrorCode().name()));
    }

    public OfferController(OfferService offerService) {
        this.offerService = offerService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('HR_ADMIN') or hasAuthority('RECRUITER')")
    public Offer createDraftOffer(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestHeader("X-User-Id") UUID userId,
            @Valid @RequestBody OfferRequest request) {
        return offerService.createDraftOffer(request, tenantId, userId);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('HR_ADMIN') or hasAuthority('RECRUITER') or hasAuthority('CANDIDATE') or hasAuthority('INTERVIEWER')")
    public List<Offer> getOffers(
            @RequestHeader(value = "X-Tenant-Id", required = false) UUID tenantId,
            @RequestHeader("X-User-Id") UUID userId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestParam(required = false) UUID candidateId,
            @RequestParam(required = false) UUID applicationId) {

        String normalizedRole = userRole == null ? "" : userRole.trim().replaceFirst("(?i)^ROLE_", "");
        if ("CANDIDATE".equalsIgnoreCase(normalizedRole)) {
            // Candidate accounts are not tenant-scoped. Always derive the candidate ID
            // from the gateway-authenticated identity and ignore caller-supplied filters.
            return offerService.getOffersForCandidate(userId);
        }

        if (tenantId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "X-Tenant-Id is required for employer offers");
        }
        return offerService.getOffers(tenantId, candidateId, applicationId);
    }

    @GetMapping("/{offerId}")
    @PreAuthorize("hasAuthority('HR_ADMIN') or hasAuthority('RECRUITER') or hasAuthority('CANDIDATE')")
    public Offer getOffer(
            @PathVariable UUID offerId,
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestHeader("X-User-Id") UUID userId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole) {
        
        Offer offer = offerService.getOffer(offerId, tenantId);
        
        if ("CANDIDATE".equals(userRole) || "ROLE_CANDIDATE".equals(userRole)) {
            if (!userId.equals(offer.getCandidateId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
            }
        }
        
        return offer;
    }

    @PatchMapping("/{offerId}")
    @PreAuthorize("hasAuthority('HR_ADMIN') or hasAuthority('RECRUITER')")
    public Offer updateOffer(
            @PathVariable UUID offerId,
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @Valid @RequestBody OfferRequest request) {
        return offerService.updateOffer(offerId, tenantId, userId, request);
    }

    @PostMapping("/{offerId}/send")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('HR_ADMIN') or hasAuthority('RECRUITER')")
    public void sendOffer(
            @PathVariable UUID offerId,
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        offerService.sendOffer(offerId, tenantId, userId);
    }

    @PostMapping("/{offerId}/accept")
    @PreAuthorize("hasAuthority('CANDIDATE')")
    public ResponseEntity<Void> acceptOffer(
            @PathVariable UUID offerId,
            @RequestHeader("X-User-Id") UUID userId) {
        boolean success = offerService.acceptOfferForCandidate(offerId, userId);
        if (success) {
            return ResponseEntity.ok().build();
        } else {
            return ResponseEntity.accepted().build();
        }
    }

    @PostMapping("/{offerId}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('CANDIDATE')")
    public void declineOffer(
            @PathVariable UUID offerId,
            @RequestHeader("X-User-Id") UUID userId) {
        offerService.declineOfferForCandidate(offerId, userId);
    }

    @GetMapping("/{offerId}/audit-logs")
    @PreAuthorize("hasAuthority('HR_ADMIN')")
    public List<com.rms.offer.entity.AuditLog> getOfferAuditLogs(
            @PathVariable UUID offerId,
            @RequestHeader("X-Tenant-Id") UUID tenantId) {
        return offerService.getOfferAuditLogs(offerId, tenantId);
    }
}
