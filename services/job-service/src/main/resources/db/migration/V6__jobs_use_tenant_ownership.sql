-- Seed jobs used one placeholder tenant for several unrelated demo companies.
-- Only remap that known placeholder, and only if it owns no recruiting records.
DO $$
DECLARE
    seed_tenant CONSTANT UUID := '00000000-0000-0000-0000-000000000001';
    related_table REGCLASS;
    has_rows BOOLEAN;
BEGIN
    IF EXISTS (SELECT 1 FROM jobs WHERE tenant_id = seed_tenant)
       AND NOT EXISTS (SELECT 1 FROM iam_db.tenants WHERE id = seed_tenant) THEN
        FOREACH related_table IN ARRAY ARRAY[
            to_regclass('ats_db.applications'), to_regclass('ats_db.pipeline_stages'),
            to_regclass('interview_db.interviews'), to_regclass('offer_db.offers')
        ] LOOP
            IF related_table IS NOT NULL THEN
                EXECUTE format('SELECT EXISTS (SELECT 1 FROM %s WHERE tenant_id = $1)', related_table)
                    INTO has_rows USING seed_tenant;
                IF has_rows THEN
                    RAISE EXCEPTION 'Cannot reassign demo jobs while % contains records for the placeholder tenant', related_table;
                END IF;
            END IF;
        END LOOP;
    END IF;
END $$;

-- Use a stable tenant UUID for each otherwise unassigned profile referenced by seed jobs.
WITH demo_profiles AS (
    SELECT DISTINCT p.id, p.legacy_name, p.legacy_tax_code,
           md5('rms:demo-job-profile:' || p.id::text)::uuid AS demo_tenant
    FROM jobs j
    JOIN iam_db.tenant_profiles p ON p.id = j.company_id
    WHERE j.tenant_id = '00000000-0000-0000-0000-000000000001'
      AND NOT EXISTS (SELECT 1 FROM iam_db.tenants t WHERE t.id = j.tenant_id)
      AND p.tenant_id IS NULL
), created_tenants AS (
    INSERT INTO iam_db.tenants (id, name, tax_code)
    SELECT demo_tenant, legacy_name, legacy_tax_code FROM demo_profiles
    RETURNING id
)
UPDATE iam_db.tenant_profiles p SET tenant_id = d.demo_tenant
FROM demo_profiles d JOIN created_tenants t ON t.id = d.demo_tenant
WHERE p.id = d.id;

UPDATE jobs j SET tenant_id = p.tenant_id
FROM iam_db.tenant_profiles p
WHERE j.tenant_id = '00000000-0000-0000-0000-000000000001'
  AND NOT EXISTS (SELECT 1 FROM iam_db.tenants t WHERE t.id = j.tenant_id)
  AND p.id = j.company_id AND p.tenant_id IS NOT NULL;

-- Keep existing valid tenant assignments even if the old company ID is stale.
ALTER TABLE jobs ADD CONSTRAINT fk_jobs_tenant
    FOREIGN KEY (tenant_id) REFERENCES iam_db.tenants(id);
ALTER TABLE jobs DROP COLUMN company_id;
