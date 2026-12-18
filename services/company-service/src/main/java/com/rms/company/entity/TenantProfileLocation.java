package com.rms.company.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(schema = "iam_db", name = "tenant_profile_locations")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TenantProfileLocation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_profile_id", nullable = false)
    private TenantProfile profile;

    @Column(nullable = false)
    private String address;
    private String city;
    private String country;

    @Column(name = "is_headquarters")
    private boolean headquarters;
}
