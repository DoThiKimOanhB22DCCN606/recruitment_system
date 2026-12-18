package com.rms.company.service;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class TenantProfileMigrationTest {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15-alpine");

    @Test
    void preservesProfileIdsAndChildrenAndLinksLegacyProfilesToTheirTenant() {
        JdbcTemplate db = new JdbcTemplate(new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        db.execute("CREATE SCHEMA iam_db");
        db.execute("CREATE TABLE iam_db.tenants (id UUID PRIMARY KEY, name VARCHAR(255), tax_code VARCHAR(50))");
        db.execute("CREATE TABLE iam_db.users (id UUID PRIMARY KEY, tenant_id UUID REFERENCES iam_db.tenants(id), role VARCHAR(50))");

        flyway().target("5").load().migrate();
        UUID tenantId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        db.update("INSERT INTO iam_db.tenants (id, name) VALUES (?, 'Tenant name')", tenantId);
        db.update("INSERT INTO iam_db.users VALUES (?, ?, 'HR_ADMIN')", ownerId, tenantId);
        Long profileId = db.queryForObject("""
                INSERT INTO company_db.companies (owner_user_uuid, owner_user_id, name, tax_code, logo_object_key)
                VALUES (?, 42, 'Old profile name', '42-TAX', 'companies/42/logo/test.png') RETURNING id
                """, Long.class, ownerId);
        db.update("INSERT INTO company_db.company_locations (company_id, address) VALUES (?, 'Office')", profileId);
        db.update("INSERT INTO company_db.company_social_links (company_id, platform, url) VALUES (?, 'WEB', 'https://example.test')", profileId);
        db.update("INSERT INTO company_db.company_images (company_id, object_key) VALUES (?, 'office.png')", profileId);

        flyway().load().migrate();

        assertThat(db.queryForObject("SELECT tenant_id FROM iam_db.tenant_profiles WHERE id = ?", UUID.class, profileId))
                .isEqualTo(tenantId);
        assertThat(db.queryForObject("SELECT logo_object_key FROM iam_db.tenant_profiles WHERE id = ?", String.class, profileId))
                .isEqualTo("companies/42/logo/test.png");
        assertThat(db.queryForObject("SELECT tax_code FROM iam_db.tenants WHERE id = ?", String.class, tenantId))
                .isEqualTo("42-TAX");
        assertThat(db.queryForObject("SELECT address FROM iam_db.tenant_profile_locations WHERE tenant_profile_id = ?", String.class, profileId))
                .isEqualTo("Office");
        assertThat(db.queryForObject("SELECT url FROM iam_db.tenant_profile_social_links WHERE tenant_profile_id = ?", String.class, profileId))
                .isEqualTo("https://example.test");
        assertThat(db.queryForObject("SELECT object_key FROM iam_db.tenant_profile_images WHERE tenant_profile_id = ?", String.class, profileId))
                .isEqualTo("office.png");
        assertThat(db.queryForObject("SELECT count(*) FROM iam_db.tenant_profiles WHERE tenant_id IS NULL", Long.class))
                .isPositive();
        Long nextId = db.queryForObject("INSERT INTO iam_db.tenant_profiles (owner_user_id) VALUES (43) RETURNING id", Long.class);
        assertThat(nextId).isGreaterThan(profileId);
    }

    private org.flywaydb.core.api.configuration.FluentConfiguration flyway() {
        return Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas("company_db");
    }
}
