-- Keep existing profile IDs, media keys and child records when moving the tables.
UPDATE companies c
SET tenant_id = NULL
WHERE c.tenant_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM iam_db.tenants t WHERE t.id = c.tenant_id);

WITH missing_profiles AS (
    SELECT c.id, u.tenant_id,
           row_number() OVER (PARTITION BY u.tenant_id
               ORDER BY CASE WHEN u.role = 'HR_ADMIN' THEN 0 ELSE 1 END, c.id) AS priority
    FROM companies c
    JOIN iam_db.users u ON u.id = c.owner_user_uuid
    WHERE c.tenant_id IS NULL AND u.tenant_id IS NOT NULL
      AND NOT EXISTS (SELECT 1 FROM companies p WHERE p.tenant_id = u.tenant_id)
)
UPDATE companies c
SET tenant_id = m.tenant_id
FROM missing_profiles m
WHERE c.id = m.id AND m.priority = 1;

UPDATE iam_db.tenants t
SET tax_code = c.tax_code
FROM companies c
WHERE c.tenant_id = t.id AND t.tax_code IS NULL AND c.tax_code IS NOT NULL;

ALTER TABLE companies ADD CONSTRAINT fk_tenant_profile_tenant
    FOREIGN KEY (tenant_id) REFERENCES iam_db.tenants(id) ON DELETE SET NULL;
ALTER TABLE companies ALTER COLUMN name DROP NOT NULL;
ALTER TABLE companies RENAME COLUMN name TO legacy_name;
ALTER TABLE companies RENAME COLUMN tax_code TO legacy_tax_code;
ALTER TABLE companies SET SCHEMA iam_db;
ALTER TABLE iam_db.companies RENAME TO tenant_profiles;

ALTER TABLE company_locations SET SCHEMA iam_db;
ALTER TABLE iam_db.company_locations RENAME TO tenant_profile_locations;
ALTER TABLE iam_db.tenant_profile_locations RENAME COLUMN company_id TO tenant_profile_id;

ALTER TABLE company_social_links SET SCHEMA iam_db;
ALTER TABLE iam_db.company_social_links RENAME TO tenant_profile_social_links;
ALTER TABLE iam_db.tenant_profile_social_links RENAME COLUMN company_id TO tenant_profile_id;

ALTER TABLE company_images SET SCHEMA iam_db;
ALTER TABLE iam_db.company_images RENAME TO tenant_profile_images;
ALTER TABLE iam_db.tenant_profile_images RENAME COLUMN company_id TO tenant_profile_id;
