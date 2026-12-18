package com.rms.company.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;

import java.util.UUID;

/** The fields owned by IAM's Tenant that the profile API displays and edits. */
@Entity
@Table(schema = "iam_db", name = "tenants")
@DynamicUpdate
@Getter
@Setter
public class TenantProfileOwner {
    @Id
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(name = "tax_code")
    private String taxCode;
}
