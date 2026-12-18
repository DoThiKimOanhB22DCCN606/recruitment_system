package com.rms.company.service;

import com.rms.company.dto.response.CompanyProfileResponse;
import com.rms.company.entity.TenantProfile;
import com.rms.company.entity.TenantProfileLocation;
import com.rms.company.entity.TenantProfileSocialLink;
import com.rms.company.minio.MinioStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CompanyMapper {

    private final MinioStorageService minioStorageService;

    public CompanyProfileResponse toResponse(TenantProfile c) {
        return CompanyProfileResponse.builder()
                .id(c.getId())
                .tenantId(c.getTenantId())
                .ownerUserUuid(c.getOwnerUserUuid())
                .ownerUserId(c.getOwnerUserId())
                .name(c.getName())
                .description(c.getDescription())
                .industry(c.getIndustry())
                .companySize(c.getCompanySize())
                .website(c.getWebsite())
                .email(c.getEmail())
                .phone(c.getPhone())
                .logoUrl(minioStorageService.generatePresignedDownloadUrl(c.getLogoObjectKey()))
                .taxCode(c.getTaxCode())
                .foundedYear(c.getFoundedYear())
                .verified(c.isVerified())
                .locations(c.getLocations().stream().map(this::toLocationDto).toList())
                .socialLinks(c.getSocialLinks().stream().map(this::toSocialDto).toList())
                .createdAt(c.getCreatedAt())
                .updatedAt(c.getUpdatedAt())
                .build();
    }

    public CompanyProfileResponse toPublicResponse(TenantProfile c) {
        CompanyProfileResponse res = toResponse(c);
        res.setOwnerUserUuid(null);
        res.setOwnerUserId(null);
        res.setTaxCode(null);
        return res;
    }

    private CompanyProfileResponse.LocationDto toLocationDto(TenantProfileLocation l) {
        return CompanyProfileResponse.LocationDto.builder()
                .id(l.getId()).address(l.getAddress()).city(l.getCity())
                .country(l.getCountry()).headquarters(l.isHeadquarters()).build();
    }

    private CompanyProfileResponse.SocialLinkDto toSocialDto(TenantProfileSocialLink s) {
        return CompanyProfileResponse.SocialLinkDto.builder()
                .id(s.getId()).platform(s.getPlatform()).url(s.getUrl()).build();
    }
}
