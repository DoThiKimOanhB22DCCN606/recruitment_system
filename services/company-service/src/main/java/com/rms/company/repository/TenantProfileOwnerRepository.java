package com.rms.company.repository;

import com.rms.company.entity.TenantProfileOwner;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface TenantProfileOwnerRepository extends JpaRepository<TenantProfileOwner, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select tenant from TenantProfileOwner tenant where tenant.id = :id")
    Optional<TenantProfileOwner> lockById(UUID id);
}
