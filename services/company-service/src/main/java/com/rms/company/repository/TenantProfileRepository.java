package com.rms.company.repository;

import com.rms.company.entity.TenantProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TenantProfileRepository extends JpaRepository<TenantProfile, Long> {
    Optional<TenantProfile> findByTenant_Id(UUID tenantId);
}
