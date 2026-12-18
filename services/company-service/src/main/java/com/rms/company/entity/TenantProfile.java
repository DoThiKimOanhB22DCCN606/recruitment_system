package com.rms.company.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(schema = "iam_db", name = "tenant_profiles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TenantProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", unique = true)
    private TenantProfileOwner tenant;

    public java.util.UUID getTenantId() {
        return tenant == null ? null : tenant.getId();
    }

    @Column(name = "owner_user_uuid", unique = true)
    private java.util.UUID ownerUserUuid;

    @Column(name = "owner_user_id")
    private Long ownerUserId;

    @Column(name = "legacy_name")
    private String legacyName;

    public String getName() {
        return tenant == null ? legacyName : tenant.getName();
    }

    public String getTaxCode() {
        return tenant == null ? legacyTaxCode : tenant.getTaxCode();
    }

    @Column(columnDefinition = "TEXT")
    private String description;

    private String industry;

    @Column(name = "company_size")
    private String companySize;

    private String website;
    private String email;
    private String phone;

    @Column(name = "logo_object_key")
    private String logoObjectKey;

    @Column(name = "legacy_tax_code")
    private String legacyTaxCode;

    @Column(name = "founded_year")
    private Integer foundedYear;

    private boolean verified;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Builder.Default
    @OneToMany(mappedBy = "profile", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<TenantProfileLocation> locations = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "profile", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<TenantProfileSocialLink> socialLinks = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "profile", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<TenantProfileImage> images = new ArrayList<>();
}
