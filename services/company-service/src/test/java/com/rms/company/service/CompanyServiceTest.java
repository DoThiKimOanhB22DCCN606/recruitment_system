package com.rms.company.service;

import com.rms.common.exception.ErrorCode;
import com.rms.common.exception.RmsException;
import com.rms.company.dto.request.CompanyProfileUpdateRequest;
import com.rms.company.entity.TenantProfile;
import com.rms.company.entity.TenantProfileOwner;
import com.rms.company.exception.ResourceNotFoundException;
import com.rms.company.messaging.UserCreatedEventListener;
import com.rms.company.minio.MinioStorageService;
import com.rms.company.repository.TenantProfileOwnerRepository;
import com.rms.company.repository.TenantProfileRepository;
import com.rms.company.service.impl.CompanyServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CompanyServiceTest {
    private static final long PROFILE_ID = 42L;
    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47};

    @Mock private TenantProfileRepository profiles;
    @Mock private TenantProfileOwnerRepository tenants;
    @Mock private MinioStorageService storage;

    private CompanyService service;
    private TenantProfileOwner tenant;
    private TenantProfile profile;
    private UUID userId;

    @BeforeEach
    void setUp() {
        service = new CompanyServiceImpl(profiles, storage, new CompanyMapper(storage), tenants);
        userId = UUID.randomUUID();
        tenant = new TenantProfileOwner();
        tenant.setId(UUID.randomUUID());
        tenant.setName("Tenant name");
        profile = TenantProfile.builder().id(PROFILE_ID).tenant(tenant).ownerUserUuid(userId)
                .legacyName("Old company name").build();
    }

    @Test
    void hrsInTheSameTenantShareTheSameProfile() {
        existingProfileForUpdate();
        assertThat(service.getProfile(tenant.getId(), userId).getId()).isEqualTo(PROFILE_ID);
        assertThat(service.getProfile(tenant.getId(), UUID.randomUUID()).getId()).isEqualTo(PROFILE_ID);
        verify(profiles, never()).save(any());
    }

    @Test
    void noProfileIsCreatedWithoutATenant() {
        when(tenants.lockById(tenant.getId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getProfile(tenant.getId(), userId))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(profiles);
    }

    @Test
    void updatesTheTenantNameAndTaxCodeAndItsProfileDetailsTogether() {
        existingProfileForUpdate();
        when(profiles.save(profile)).thenReturn(profile);
        CompanyProfileUpdateRequest request = new CompanyProfileUpdateRequest();
        request.setName("  New name  ");
        request.setTaxCode("TAX-001");
        request.setDescription("About the company");
        CompanyProfileUpdateRequest.LocationRequest office = new CompanyProfileUpdateRequest.LocationRequest();
        office.setAddress("Office");
        request.setLocations(List.of(office));

        var result = service.updateProfile(tenant.getId(), userId, request);

        assertThat(tenant.getName()).isEqualTo("New name");
        assertThat(tenant.getTaxCode()).isEqualTo("TAX-001");
        assertThat(result.getDescription()).isEqualTo("About the company");
        assertThat(profile.getLocations().getFirst().getProfile()).isSameAs(profile);
        assertThat(result.getLocations().getFirst().getAddress()).isEqualTo("Office");
    }

    @Test
    void registrationEventCreatesAProfileForTheTenant() {
        when(tenants.lockById(tenant.getId())).thenReturn(Optional.of(tenant));
        var listener = new UserCreatedEventListener(service);
        listener.onUserCreated(new UserCreatedEventListener.UserCreatedEvent(
                "USER_CREATED", userId, "hr@example.test", "HR_ADMIN", tenant.getId(), "correlation", Instant.now()));
        verify(profiles).save(argThat(item -> item.getTenant() == tenant
                && userId.equals(item.getOwnerUserUuid()) && "hr@example.test".equals(item.getEmail())));
    }

    @Test
    void publicProfileUsesTenantNameAndHidesPrivateFields() {
        tenant.setName("Renamed by administrator");
        tenant.setTaxCode("PRIVATE");
        when(profiles.findById(PROFILE_ID)).thenReturn(Optional.of(profile));
        var result = service.getById(PROFILE_ID);
        assertThat(result.getName()).isEqualTo("Renamed by administrator");
        assertThat(result.getTaxCode()).isNull();
        assertThat(result.getOwnerUserUuid()).isNull();
    }

    @Test
    void publicProfileKeepsExistingNumericIdsForLegacyUnlinkedCompanyRecords() {
        TenantProfile legacy = TenantProfile.builder().id(PROFILE_ID).legacyName("Historical name").build();
        when(profiles.findById(PROFILE_ID)).thenReturn(Optional.of(legacy));
        assertThat(service.getById(PROFILE_ID).getName()).isEqualTo("Historical name");
    }

    @Test
    void brandingAndBothLogoEndpointsReadTheSameTenantProfile() {
        profile.setLogoObjectKey("logo.png");
        when(tenants.findById(tenant.getId())).thenReturn(Optional.of(tenant));
        when(profiles.findByTenant_Id(tenant.getId())).thenReturn(Optional.of(profile));
        when(storage.downloadLogo("logo.png")).thenReturn(PNG);

        var brand = service.getBrandByTenant(tenant.getId());
        assertThat(brand.name()).isEqualTo("Tenant name");
        assertThat(brand.hasLogo()).isTrue();
        assertThat(service.getLogo(tenant.getId(), userId)).isEqualTo(PNG);
        assertThat(service.getPublicLogoByTenant(tenant.getId())).isEqualTo(PNG);
    }

    @Test
    void replacingLogoRemovesTheOldObjectOnlyAfterCommit() {
        existingProfileForUpdate();
        profile.setLogoObjectKey("old.png");
        when(profiles.save(profile)).thenReturn(profile);
        when(storage.uploadLogo(eq(PROFILE_ID), any())).thenReturn("new.png");

        TransactionSynchronizationManager.initSynchronization();
        try {
            service.uploadLogo(tenant.getId(), userId, logo(PNG));
            assertThat(profile.getLogoObjectKey()).isEqualTo("new.png");
            verify(storage, never()).deleteObject(any());
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(callback -> callback.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
            verify(storage).deleteObject("old.png");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void uploadLogoRejectsFilesOverTwoMegabytes() {
        existingProfileForUpdate();
        assertThatThrownBy(() -> service.uploadLogo(tenant.getId(), userId, logo(new byte[2_097_153])))
                .isInstanceOfSatisfying(RmsException.class,
                        failure -> assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.ERR_FILE_TOO_LARGE));
    }

    @Test
    void uploadLogoRejectsInvalidMagicBytes() {
        existingProfileForUpdate();
        assertThatThrownBy(() -> service.uploadLogo(tenant.getId(), userId, logo(new byte[] {1, 2, 3, 4})))
                .isInstanceOfSatisfying(RmsException.class,
                        failure -> assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.ERR_INVALID_FILE_TYPE));
    }

    private void existingProfileForUpdate() {
        when(tenants.lockById(tenant.getId())).thenReturn(Optional.of(tenant));
        when(profiles.findByTenant_Id(tenant.getId())).thenReturn(Optional.of(profile));
    }

    private MockMultipartFile logo(byte[] bytes) {
        return new MockMultipartFile("file", "logo.png", "image/png", bytes);
    }
}
