package com.rms.company.service.impl;

import com.rms.company.dto.request.CompanyProfileUpdateRequest;
import com.rms.company.dto.response.CompanyProfileResponse;
import com.rms.company.dto.response.CompanyBrandResponse;
import com.rms.company.dto.response.InternalCompanyResponse;
import com.rms.company.entity.TenantProfile;
import com.rms.company.entity.TenantProfileOwner;
import com.rms.company.entity.TenantProfileLocation;
import com.rms.company.entity.TenantProfileSocialLink;
import com.rms.company.exception.ResourceNotFoundException;
import com.rms.company.minio.MinioStorageService;
import com.rms.company.repository.TenantProfileRepository;
import com.rms.company.repository.TenantProfileOwnerRepository;
import com.rms.company.service.CompanyMapper;
import com.rms.company.service.CompanyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class CompanyServiceImpl implements CompanyService {

    private final TenantProfileRepository profileRepository;
    private final MinioStorageService minioStorageService;
    private final CompanyMapper mapper;
    private final TenantProfileOwnerRepository tenantRepository;

    @Override
    public CompanyProfileResponse getProfile(UUID tenantId, UUID userId) {
        return mapper.toResponse(getOrCreateProfile(tenantId, userId));
    }

    @Override
    public CompanyProfileResponse updateProfile(UUID tenantId, UUID userId, CompanyProfileUpdateRequest request) {
        TenantProfile company = getOrCreateProfile(tenantId, userId);
        company.getTenant().setName(request.getName().trim());
        company.getTenant().setTaxCode(request.getTaxCode());
        company.setLegacyName(company.getName());
        company.setLegacyTaxCode(company.getTaxCode());
        return updateProfileInternal(company, request);
    }

    @Override
    public CompanyProfileResponse uploadLogo(UUID tenantId, UUID userId, MultipartFile file) {
        return uploadLogoInternal(getOrCreateProfile(tenantId, userId), file);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] getLogo(UUID tenantId, UUID userId) {
        return getPublicLogoByTenant(tenantId);
    }

    @Override
    @Transactional(readOnly = true)
    public CompanyBrandResponse getBrandByTenant(UUID tenantId) {
        TenantProfileOwner tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        String objectKey = profileRepository.findByTenant_Id(tenantId)
                .map(TenantProfile::getLogoObjectKey).orElse(null);
        return new CompanyBrandResponse(tenant.getName(), objectKey != null,
                objectKey == null ? null : Integer.toHexString(objectKey.hashCode()));
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] getPublicLogoByTenant(UUID tenantId) {
        TenantProfile company = profileRepository.findByTenant_Id(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Company not found for tenant"));
        if (company.getLogoObjectKey() == null) {
            throw new ResourceNotFoundException("Company logo not found");
        }
        return minioStorageService.downloadLogo(company.getLogoObjectKey());
    }

    @Override
    public CompanyProfileResponse deleteLogo(UUID tenantId, UUID userId) {
        return deleteLogoInternal(getOrCreateProfile(tenantId, userId));
    }

    @Override
    public InternalCompanyResponse getInternalCompanyByTenant(UUID tenantId, UUID userId) {
        return internalResponse(getOrCreateProfile(tenantId, userId));
    }

    @Override
    @Transactional(readOnly = true)
    public CompanyProfileResponse getById(Long companyId) {
        TenantProfile company = profileRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company not found: " + companyId));
        return mapper.toPublicResponse(company);
    }

    private CompanyProfileResponse updateProfileInternal(TenantProfile company, CompanyProfileUpdateRequest request) {
        company.setDescription(request.getDescription());
        company.setIndustry(request.getIndustry());
        company.setCompanySize(request.getCompanySize());
        company.setWebsite(request.getWebsite());
        company.setEmail(request.getEmail());
        company.setPhone(request.getPhone());
        company.setFoundedYear(request.getFoundedYear());

        replaceLocations(company, request.getLocations());
        replaceSocialLinks(company, request.getSocialLinks());

        return mapper.toResponse(profileRepository.save(company));
    }

    private CompanyProfileResponse uploadLogoInternal(TenantProfile company, MultipartFile file) {
        // 1. File size validation (<= 2MB: 2,097,152 bytes)
        if (file == null || file.isEmpty() || file.getSize() > 2_097_152) {
            throw new com.rms.common.exception.RmsException(
                    com.rms.common.exception.ErrorCode.ERR_FILE_TOO_LARGE,
                    "File size exceeds 2MB limit for company logos");
        }

        // 2. Binary magic-byte validation (JPEG: FF D8 FF, PNG: 89 50 4E 47)
        try (var is = file.getInputStream()) {
            byte[] header = new byte[4];
            int read = is.read(header);
            boolean isJpeg = read >= 3 && (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF;
            boolean isPng = read >= 4 && (header[0] & 0xFF) == 0x89 && (header[1] & 0xFF) == 0x50 && (header[2] & 0xFF) == 0x4E && (header[3] & 0xFF) == 0x47;
            if (!isJpeg && !isPng) {
                throw new com.rms.common.exception.RmsException(
                        com.rms.common.exception.ErrorCode.ERR_INVALID_FILE_TYPE,
                        "Invalid image format: only JPEG and PNG files are permitted");
            }
        } catch (com.rms.common.exception.RmsException e) {
            throw e;
        } catch (Exception e) {
            throw new com.rms.common.exception.RmsException(
                    com.rms.common.exception.ErrorCode.ERR_INVALID_FILE_TYPE,
                    "Could not read uploaded logo file content");
        }

        String previousKey = company.getLogoObjectKey();
        String objectKey = minioStorageService.uploadLogo(company.getId(), file);
        removeUnusedLogoAfterTransaction(previousKey, objectKey);
        company.setLogoObjectKey(objectKey);

        return mapper.toResponse(profileRepository.save(company));
    }

    private CompanyProfileResponse deleteLogoInternal(TenantProfile company) {
        if (company.getLogoObjectKey() != null) {
            removeUnusedLogoAfterTransaction(company.getLogoObjectKey(), null);
            company.setLogoObjectKey(null);
        }
        return mapper.toResponse(profileRepository.save(company));
    }

    @Override
    @Transactional(readOnly = true)
    public InternalCompanyResponse getInternalCompany(Long companyId) {
        TenantProfile company = profileRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company not found: " + companyId));
        return internalResponse(company);
    }

    private InternalCompanyResponse internalResponse(TenantProfile company) {
        return new InternalCompanyResponse(
                company.getId(),
                company.getName(),
                minioStorageService.generatePresignedDownloadUrl(company.getLogoObjectKey()),
                company.isVerified()
        );
    }

    private void removeUnusedLogoAfterTransaction(String previousKey, String uploadedKey) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                String unusedKey = switch (status) {
                    case STATUS_COMMITTED -> previousKey;
                    case STATUS_ROLLED_BACK -> uploadedKey;
                    default -> null;
                };
                if (unusedKey != null) {
                    try {
                        minioStorageService.deleteObject(unusedKey);
                    } catch (RuntimeException e) {
                        log.warn("Could not remove unreferenced logo {}", unusedKey, e);
                    }
                }
            }
        });
    }

    @Override
    public void initializeProfile(UUID tenantId, UUID userId, String email) {
        tenantRepository.lockById(tenantId).ifPresent(tenant -> findOrCreateProfile(tenant, userId, email));
    }

    private TenantProfile getOrCreateProfile(UUID tenantId, UUID userId) {
        TenantProfileOwner tenant = tenantRepository.lockById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        return findOrCreateProfile(tenant, userId, null);
    }

    private TenantProfile findOrCreateProfile(TenantProfileOwner tenant, UUID userId, String email) {
        // A row lock on the tenant serializes creation by concurrent HR requests.
        return profileRepository.findByTenant_Id(tenant.getId())
                .orElseGet(() -> profileRepository.save(TenantProfile.builder()
                        .tenant(tenant)
                        .legacyName(tenant.getName())
                        .legacyTaxCode(tenant.getTaxCode())
                        .ownerUserUuid(userId)
                        .ownerUserId(userId.getMostSignificantBits() & Long.MAX_VALUE)
                        .email(email)
                        .build()));
    }

    private void replaceLocations(TenantProfile company, List<CompanyProfileUpdateRequest.LocationRequest> items) {
        company.getLocations().clear();
        if (items == null) return;
        items.forEach(i -> company.getLocations().add(TenantProfileLocation.builder()
                .profile(company).address(i.getAddress()).city(i.getCity())
                .country(i.getCountry()).headquarters(i.isHeadquarters()).build()));
    }

    private void replaceSocialLinks(TenantProfile company, List<CompanyProfileUpdateRequest.SocialLinkRequest> items) {
        company.getSocialLinks().clear();
        if (items == null) return;
        items.forEach(i -> company.getSocialLinks().add(TenantProfileSocialLink.builder()
                .profile(company).platform(i.getPlatform()).url(i.getUrl()).build()));
    }
}
