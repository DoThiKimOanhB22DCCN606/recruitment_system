package com.rms.company.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(schema = "iam_db", name = "tenant_profile_social_links")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TenantProfileSocialLink {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_profile_id", nullable = false)
    private TenantProfile profile;

    @Column(nullable = false)
    private String platform;

    @Column(nullable = false)
    private String url;
}
