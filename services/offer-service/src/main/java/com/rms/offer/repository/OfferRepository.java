package com.rms.offer.repository;

import com.rms.offer.entity.Offer;
import com.rms.offer.entity.OfferStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OfferRepository extends JpaRepository<Offer, UUID> {
    Page<Offer> findAllByTenantId(UUID tenantId, Pageable pageable);
    Page<Offer> findAllByTenantIdAndCandidateId(UUID tenantId, UUID candidateId, Pageable pageable);
    List<Offer> findAllByStatus(OfferStatus status);
    
    Optional<Offer> findByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Offer o WHERE o.id = :id AND o.tenantId = :tenantId")
    Optional<Offer> findForUpdateByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    // Serialize responses across different offers for the same candidate and company.
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(:lockKey)", nativeQuery = true)
    int lockCandidateResponse(@Param("lockKey") long lockKey);

    boolean existsByCandidateIdAndTenantIdAndStatus(UUID candidateId, UUID tenantId, OfferStatus status);

    List<Offer> findAllByCandidateId(UUID candidateId);
    List<Offer> findAllByCandidateIdAndTenantId(UUID candidateId, UUID tenantId);
    List<Offer> findAllByApplicationIdAndTenantId(UUID applicationId, UUID tenantId);
    
    @Query("SELECT o FROM Offer o WHERE o.status = com.rms.offer.entity.OfferStatus.SENT AND o.expiryDate < :date")
    List<Offer> findExpiredSentOffers(java.time.LocalDate date);
}
