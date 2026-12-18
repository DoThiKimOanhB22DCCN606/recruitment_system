-- =====================================================================================
-- Comprehensive manual-test world for every RMS function. Replaces seed-demo,
-- seed-ai-ranking and seed-recommendations. Run with seed-full.ps1 (it also runs
-- verify-seed.sql, uploads the CV files and reindexes job search).
--
-- Re-runnable, and a re-run RESETS the demo world: the recruitment data (pipeline stages,
-- applications, stage history, notifications, interviews, offers) of the four demo tenants
-- and the profiles of the demo candidates are rebuilt from this file. Jobs you created
-- yourself are kept; applications/interviews/offers you created in the demo tenants are not.
--
-- The services share no foreign keys, so this file keeps the cross-service links itself
-- (verify-seed.sql checks them):
--   candidate.user_uuid = IAM user id = application.candidate_id
--   application.job_id  = 00000000-0000-0000-0000-<hex job id>   (pg_temp.job_uuid)
--   application.cv_id   = 00000000-0000-0001-0000-<hex cv id>    (pg_temp.cv_uuid)
--   tenant of company = tenant of its users, jobs, stages, applications, interviews, offers
-- All dates are relative to today so the data never goes stale.
--
-- AI note: the matching texts of candidates 91001-91004, 91011-91020 and jobs 91001-91005,
-- 91101-91121 are unchanged from the earlier seeds, so the AI ranking and recommendation
-- results documented in README.md stay true.
-- =====================================================================================
CREATE EXTENSION IF NOT EXISTS pgcrypto;

BEGIN;

-- ------------------------------------------------------------------------------ helpers
CREATE FUNCTION pg_temp.tid(n int) RETURNS uuid LANGUAGE sql IMMUTABLE AS
$$ SELECT ('10000000-0000-4000-8000-' || lpad(n::text, 12, '0'))::uuid $$;
CREATE FUNCTION pg_temp.uid(n int) RETURNS uuid LANGUAGE sql IMMUTABLE AS
$$ SELECT ('20000000-0000-4000-8000-' || lpad(n::text, 12, '0'))::uuid $$;
CREATE FUNCTION pg_temp.job_uuid(id bigint) RETURNS uuid LANGUAGE sql IMMUTABLE AS
$$ SELECT ('00000000-0000-0000-0000-' || lpad(to_hex(id), 12, '0'))::uuid $$;
CREATE FUNCTION pg_temp.cv_uuid(id bigint) RETURNS uuid LANGUAGE sql IMMUTABLE AS
$$ SELECT ('00000000-0000-0001-0000-' || lpad(to_hex(id), 12, '0'))::uuid $$;
-- Default pipeline: 1 New, 2 Screening, 3 Interviewing, 4 Offered, 5 Hired, 6 Rejected.
-- Jobs 91001/91004 keep the stage ids of the original seed.
CREATE FUNCTION pg_temp.stage_uuid(job bigint, seq int) RETURNS uuid LANGUAGE sql IMMUTABLE AS $$
    SELECT (CASE job
        WHEN 91001 THEN '30000000-0000-4000-8000-' || lpad(seq::text, 12, '0')
        WHEN 91004 THEN '40000000-0000-4000-8000-' || lpad(seq::text, 12, '0')
        ELSE '5a000000-0000-4000-8000-' || lpad(to_hex(job), 8, '0') || lpad(seq::text, 4, '0')
    END)::uuid $$;
CREATE FUNCTION pg_temp.stage_name(seq int) RETURNS text LANGUAGE sql IMMUTABLE AS
$$ SELECT (ARRAY['New', 'Screening', 'Interviewing', 'Offered', 'Hired', 'Rejected'])[seq] $$;
-- Same hashing as IAM JwtTokenProvider.hashToken: base64url(sha256(raw)) without padding.
CREATE FUNCTION pg_temp.token_hash(raw text) RETURNS text LANGUAGE sql IMMUTABLE AS
$$ SELECT rtrim(translate(encode(digest(raw, 'sha256'), 'base64'), '+/', '-_'), '=') $$;

-- =====================================================================================
-- 1. IAM: tenants, users, company registrations, invitations
-- =====================================================================================
INSERT INTO iam_db.tenants (id, name, status, contact_email, tax_code) VALUES
    (pg_temp.tid(1), 'Demo Technology Group', 'ACTIVE',    'hr@demo.rms',         'DEMO-0001'),
    (pg_temp.tid(2), 'Saigon Fintech',        'ACTIVE',    'hr.fintech@demo.rms', 'DEMO-0101'),
    (pg_temp.tid(3), 'Mekong Digital',        'ACTIVE',    'hr.mekong@demo.rms',  'DEMO-0102'),
    (pg_temp.tid(4), 'Hanoi Retail Tech',     'SUSPENDED', 'hr.retail@demo.rms',  'DEMO-0103')
ON CONFLICT (id) DO UPDATE SET
    name = EXCLUDED.name, status = EXCLUDED.status, contact_email = EXCLUDED.contact_email,
    tax_code = EXCLUDED.tax_code, updated_at = NOW();

-- Password for every account: Demo123!
INSERT INTO iam_db.users (id, tenant_id, email, password_hash, role, status, privacy_accepted_at, full_name)
VALUES (gen_random_uuid(), NULL, 'sysadmin@rms.local', crypt('Demo123!', gen_salt('bf', 10)),
        'SYS_ADMIN', 'ACTIVE', NOW(), 'Demo System Admin')
ON CONFLICT (email) DO UPDATE SET
    password_hash = EXCLUDED.password_hash, role = EXCLUDED.role, status = EXCLUDED.status,
    full_name = EXCLUDED.full_name, failed_login_attempts = 0, lockout_until = NULL;

INSERT INTO iam_db.users (id, tenant_id, email, password_hash, role, status, privacy_accepted_at, full_name)
SELECT pg_temp.uid(u.n), CASE WHEN u.t IS NULL THEN NULL ELSE pg_temp.tid(u.t) END, u.email,
       crypt('Demo123!', gen_salt('bf', 10)), u.role, u.status, NOW(), u.full_name
FROM (VALUES
    -- Demo Technology Group
    (1,   1,    'hr@demo.rms',                'HR_ADMIN',  'ACTIVE',               'Hanh Nguyen'),
    (2,   1,    'recruiter@demo.rms',         'RECRUITER', 'ACTIVE',               'Minh Tran'),
    (8,   1,    'recruiter.locked@demo.rms',  'RECRUITER', 'LOCKED',               'Khanh Vo'),
    (9,   1,    'recruiter.old@demo.rms',     'RECRUITER', 'DEACTIVATED',          'Hieu Pham'),
    -- Saigon Fintech, Mekong Digital, Hanoi Retail Tech (suspended)
    (101, 2,    'hr.fintech@demo.rms',        'HR_ADMIN',  'ACTIVE',               'Thao Le'),
    (103, 2,    'recruiter.fintech@demo.rms', 'RECRUITER', 'ACTIVE',               'Vy Pham'),
    (102, 3,    'hr.mekong@demo.rms',         'HR_ADMIN',  'ACTIVE',               'Tuan Nguyen'),
    (104, 3,    'recruiter.mekong@demo.rms',  'RECRUITER', 'ACTIVE',               'Long Huynh'),
    (105, 4,    'hr.retail@demo.rms',         'HR_ADMIN',  'ACTIVE',               'Nga Dao'),
    -- Company registrations waiting for / rejected by the system administrator
    (7,   NULL, 'pending.hr@demo.rms',        'HR_ADMIN',  'PENDING_APPROVAL',     'Pending HR Admin'),
    (10,  NULL, 'rejected.hr@demo.rms',       'HR_ADMIN',  'REJECTED',             'Lam Ho'),
    -- Candidates (3-6 and 11-20 from the earlier seeds, 21-27 new)
    (3,   NULL, 'candidate@demo.rms',         'CANDIDATE', 'ACTIVE',               'An Nguyen'),
    (4,   NULL, 'candidate2@demo.rms',        'CANDIDATE', 'ACTIVE',               'Binh Le'),
    (5,   NULL, 'candidate3@demo.rms',        'CANDIDATE', 'ACTIVE',               'Chi Pham'),
    (6,   NULL, 'candidate4@demo.rms',        'CANDIDATE', 'ACTIVE',               'Duc Ho'),
    (11,  NULL, 'ai.giang@demo.rms',          'CANDIDATE', 'ACTIVE',               'Giang Vo'),
    (12,  NULL, 'ai.hoa@demo.rms',            'CANDIDATE', 'ACTIVE',               'Hoa Tran'),
    (13,  NULL, 'ai.khoa@demo.rms',           'CANDIDATE', 'ACTIVE',               'Khoa Dang'),
    (14,  NULL, 'ai.lan@demo.rms',            'CANDIDATE', 'ACTIVE',               'Lan Phan'),
    (15,  NULL, 'ai.mai@demo.rms',            'CANDIDATE', 'ACTIVE',               'Mai Bui'),
    (16,  NULL, 'ai.nam@demo.rms',            'CANDIDATE', 'ACTIVE',               'Nam Do'),
    (17,  NULL, 'ai.oanh@demo.rms',           'CANDIDATE', 'ACTIVE',               'Oanh Ly'),
    (18,  NULL, 'ai.phuc@demo.rms',           'CANDIDATE', 'ACTIVE',               'Phuc Ngo'),
    (19,  NULL, 'ai.quynh@demo.rms',          'CANDIDATE', 'ACTIVE',               'Quynh Vu'),
    (20,  NULL, 'ai.son@demo.rms',            'CANDIDATE', 'ACTIVE',               'Son Truong'),
    (21,  NULL, 'ai.tam@demo.rms',            'CANDIDATE', 'ACTIVE',               'Tam Huynh'),
    (22,  NULL, 'ai.uyen@demo.rms',           'CANDIDATE', 'ACTIVE',               'Uyen Dinh'),
    (23,  NULL, 'ai.vinh@demo.rms',           'CANDIDATE', 'ACTIVE',               'Vinh Lam'),
    (24,  NULL, 'full.cv@demo.rms',           'CANDIDATE', 'ACTIVE',               'Xuan Mai'),
    (25,  NULL, 'otw.expiring@demo.rms',      'CANDIDATE', 'ACTIVE',               'Yen Chau'),
    (26,  NULL, 'empty.candidate@demo.rms',   'CANDIDATE', 'ACTIVE',               'Bao Ngo'),
    -- Email verification is no longer part of registration (IAM migration V13),
    -- so this formerly unverified demo account is seeded as active.
    (27,  NULL, 'new.candidate@demo.rms',     'CANDIDATE', 'ACTIVE',               'Cuong Ha')
) AS u(n, t, email, role, status, full_name)
ON CONFLICT (email) DO UPDATE SET
    tenant_id = EXCLUDED.tenant_id, password_hash = EXCLUDED.password_hash, role = EXCLUDED.role,
    status = EXCLUDED.status, full_name = EXCLUDED.full_name,
    failed_login_attempts = 0, lockout_until = NULL,
    pending_company_name = NULL, pending_contact_email = NULL, pending_tax_code = NULL;

-- Locked after too many failed logins; the far-future lockout keeps it locked between re-seeds.
UPDATE iam_db.users SET failed_login_attempts = 5, lockout_until = NOW() + INTERVAL '10 years'
WHERE email = 'recruiter.locked@demo.rms';

UPDATE iam_db.users SET pending_company_name = 'NextWave Digital', pending_contact_email = 'contact@nextwave.demo',
       pending_tax_code = 'DEMO-0002'
WHERE email = 'pending.hr@demo.rms';
UPDATE iam_db.users SET pending_company_name = 'Blue Ocean Studio', pending_contact_email = 'contact@blueocean.demo',
       pending_tax_code = 'DEMO-0003'
WHERE email = 'rejected.hr@demo.rms';

-- Invitations from hr@demo.rms. Raw tokens (for /invite/accept?token=...): demo-invite-pending
-- (valid), demo-invite-expired (expired), demo-invite-accepted (already used).
INSERT INTO iam_db.invitations (id, tenant_id, invited_email, role, invited_by, token_hash, expires_at, accepted, created_at)
VALUES
    ('c1000000-0000-4000-8000-000000000001', pg_temp.tid(1), 'new.recruiter@demo.rms', 'RECRUITER', pg_temp.uid(1),
     pg_temp.token_hash('demo-invite-pending'),  NOW() + INTERVAL '72 hours', FALSE, NOW() - INTERVAL '1 hour'),
    ('c1000000-0000-4000-8000-000000000002', pg_temp.tid(1), 'late.recruiter@demo.rms', 'RECRUITER', pg_temp.uid(1),
     pg_temp.token_hash('demo-invite-expired'),  NOW() - INTERVAL '2 days',   FALSE, NOW() - INTERVAL '5 days'),
    ('c1000000-0000-4000-8000-000000000003', pg_temp.tid(1), 'recruiter@demo.rms', 'RECRUITER', pg_temp.uid(1),
     pg_temp.token_hash('demo-invite-accepted'), NOW() - INTERVAL '27 days',  TRUE,  NOW() - INTERVAL '30 days')
ON CONFLICT (id) DO UPDATE SET
    invited_email = EXCLUDED.invited_email, token_hash = EXCLUDED.token_hash,
    expires_at = EXCLUDED.expires_at, accepted = EXCLUDED.accepted, created_at = EXCLUDED.created_at;

INSERT INTO iam_db.audit_logs (id, tenant_id, actor_id, action_type, entity_type, entity_id, before_state, after_state, ip_address, device_info, created_at)
SELECT a.id::uuid, a.tenant, (SELECT id FROM iam_db.users WHERE email = a.actor), a.action, a.entity, a.entity_id,
       a.before::jsonb, a.after::jsonb, '127.0.0.1', 'Demo browser', NOW() - (a.days || ' days')::interval
FROM (VALUES
    ('c0000000-0000-4000-8000-000000000001', pg_temp.tid(1), 'hr@demo.rms', 'TENANT_CREATED', 'TENANT', pg_temp.tid(1)::text,
     NULL, '{"name":"Demo Technology Group"}', 90),
    ('c0000000-0000-4000-8000-000000000003', pg_temp.tid(4), 'sysadmin@rms.local', 'TENANT_SUSPENDED', 'TENANT', pg_temp.tid(4)::text,
     '{"status":"ACTIVE"}', '{"status":"SUSPENDED"}', 6),
    ('c0000000-0000-4000-8000-000000000004', NULL, 'sysadmin@rms.local', 'COMPANY_REGISTRATION_REJECTED', 'USER', pg_temp.uid(10)::text,
     '{"status":"PENDING_APPROVAL"}', '{"status":"REJECTED","company":"Blue Ocean Studio"}', 3),
    ('c0000000-0000-4000-8000-000000000005', pg_temp.tid(1), 'hr@demo.rms', 'USER_DEACTIVATED', 'USER', pg_temp.uid(9)::text,
     '{"status":"ACTIVE"}', '{"status":"DEACTIVATED"}', 20),
    ('c0000000-0000-4000-8000-000000000006', pg_temp.tid(1), 'hr@demo.rms', 'INVITATION_SENT', 'INVITATION',
     'c1000000-0000-4000-8000-000000000001', NULL, '{"email":"new.recruiter@demo.rms","role":"RECRUITER"}', 0)
) AS a(id, tenant, actor, action, entity, entity_id, before, after, days)
ON CONFLICT (id) DO NOTHING;

-- =====================================================================================
-- 2. Company profiles (one per tenant)
-- =====================================================================================
INSERT INTO iam_db.tenant_profiles
    (id, owner_user_id, owner_user_uuid, tenant_id, legacy_name, description, industry, company_size, website, email, phone, legacy_tax_code, founded_year, verified)
VALUES
    (91001, 91001, pg_temp.uid(1), pg_temp.tid(1), 'Demo Technology Group',
     'A sample software company for exercising employer workflows.', 'Information Technology', '51-200',
     'https://example.com', 'hr@demo.rms', '+84-900-000-001', 'DEMO-0001', 2016, TRUE),
    (91002, 91101, pg_temp.uid(101), pg_temp.tid(2), 'Saigon Fintech',
     'Digital payments and lending platform.', 'Financial Services', '201-500',
     'https://example.com/fintech', 'hr.fintech@demo.rms', '+84-900-000-101', 'DEMO-0101', 2018, TRUE),
    (91003, 91102, pg_temp.uid(102), pg_temp.tid(3), 'Mekong Digital',
     'Product studio building web and mobile apps.', 'Information Technology', '51-200',
     'https://example.com/mekong', 'hr.mekong@demo.rms', '+84-900-000-102', 'DEMO-0102', 2020, TRUE),
    (91004, 91105, pg_temp.uid(105), pg_temp.tid(4), 'Hanoi Retail Tech',
     'Point-of-sale and store analytics for retail chains. Account suspended by the platform.', 'Retail', '11-50',
     'https://example.com/retail', 'hr.retail@demo.rms', '+84-900-000-105', 'DEMO-0103', 2019, FALSE)
ON CONFLICT (id) DO UPDATE SET
    owner_user_id = EXCLUDED.owner_user_id, owner_user_uuid = EXCLUDED.owner_user_uuid, tenant_id = EXCLUDED.tenant_id,
    legacy_name = EXCLUDED.legacy_name, description = EXCLUDED.description, industry = EXCLUDED.industry,
    company_size = EXCLUDED.company_size, website = EXCLUDED.website, email = EXCLUDED.email, phone = EXCLUDED.phone,
    legacy_tax_code = EXCLUDED.legacy_tax_code, founded_year = EXCLUDED.founded_year, verified = EXCLUDED.verified;

INSERT INTO iam_db.tenant_profile_locations (tenant_profile_id, address, city, country, is_headquarters)
SELECT l.company_id, l.address, l.city, 'Vietnam', l.hq
FROM (VALUES
    (91001, '12 Nguyen Hue',      'Ho Chi Minh City', TRUE),  (91001, '25 Bach Dang', 'Da Nang', FALSE),
    (91002, '99 Le Loi',          'Ho Chi Minh City', TRUE),  (91002, '18 Ly Thuong Kiet', 'Ha Noi', FALSE),
    (91003, '7 Hoa Binh',         'Can Tho',          FALSE), (91003, '40 Pasteur', 'Ho Chi Minh City', TRUE),
    (91004, '55 Tran Duy Hung',   'Ha Noi',           TRUE)
) AS l(company_id, address, city, hq)
WHERE NOT EXISTS (SELECT 1 FROM iam_db.tenant_profile_locations x WHERE x.tenant_profile_id = l.company_id AND x.address = l.address);

INSERT INTO iam_db.tenant_profile_social_links (tenant_profile_id, platform, url)
SELECT s.company_id, s.platform, s.url
FROM (VALUES
    (91001, 'LINKEDIN', 'https://www.linkedin.com/company/demo-rms'), (91001, 'FACEBOOK', 'https://facebook.com/demo-rms'),
    (91002, 'LINKEDIN', 'https://www.linkedin.com/company/saigon-fintech-demo'),
    (91003, 'LINKEDIN', 'https://www.linkedin.com/company/mekong-digital-demo'), (91003, 'FACEBOOK', 'https://facebook.com/mekong-digital-demo'),
    (91004, 'LINKEDIN', 'https://www.linkedin.com/company/hanoi-retail-tech-demo')
) AS s(company_id, platform, url)
WHERE NOT EXISTS (SELECT 1 FROM iam_db.tenant_profile_social_links x WHERE x.tenant_profile_id = s.company_id AND x.platform = s.platform);

-- =====================================================================================
-- 3. Candidate profiles
-- =====================================================================================
INSERT INTO candidate_db.candidates
    (id, user_id, user_uuid, full_name, email, phone, date_of_birth, gender, address, headline, summary, open_to_work, open_to_work_until, warning_sent_at)
SELECT c.id, c.id, pg_temp.uid(c.n), c.full_name, c.email, c.phone, c.dob::date, 'OTHER', c.address, c.headline, c.summary,
       c.otw, CASE WHEN c.otw THEN NOW() + (c.otw_days || ' days')::interval END, NULL
FROM (VALUES
    -- Matching texts of 91001-91004 and 91011-91020 are unchanged (see the AI note at the top).
    (91001, 3,  'An Nguyen',  'candidate@demo.rms',  '+84-900-100-001', '1998-04-12', 'Ho Chi Minh City',
     'Junior Java Developer', 'Java and Spring Boot developer with internship experience.', TRUE, 30),
    (91002, 4,  'Binh Le',    'candidate2@demo.rms', '+84-900-100-002', '1996-08-20', 'Da Nang',
     'Backend Engineer', 'Backend engineer experienced with APIs and relational databases.', TRUE, 30),
    (91003, 5,  'Chi Pham',   'candidate3@demo.rms', '+84-900-100-003', '1997-02-15', 'Ha Noi',
     'Frontend Developer', 'React developer interested in product-focused teams.', TRUE, 30),
    (91004, 6,  'Duc Ho',     'candidate4@demo.rms', '+84-900-100-004', '1995-11-03', 'Ho Chi Minh City',
     'QA Engineer', 'Quality engineer with automation and testing experience.', FALSE, 0),
    (91011, 11, 'Giang Vo',   'ai.giang@demo.rms',   '+84-900-200-011', '1999-03-10', 'Ho Chi Minh City',
     'Java Spring Boot Developer', 'Two years building REST APIs with Java, Spring Boot and PostgreSQL. Writes unit and integration tests with JUnit.', TRUE, 30),
    (91012, 12, 'Hoa Tran',   'ai.hoa@demo.rms',     '+84-900-200-012', '1998-07-21', 'Ha Noi',
     'Backend Developer (Kotlin, Java)', 'Backend developer working on Spring microservices, MySQL and message queues.', TRUE, 30),
    (91013, 13, 'Khoa Dang',  'ai.khoa@demo.rms',    '+84-900-200-013', '2001-11-02', 'Ho Chi Minh City',
     'Fresh Graduate Software Engineer', 'Recent computer science graduate. Final-year project was a Java web application with a SQL database.', TRUE, 30),
    (91014, 14, 'Lan Phan',   'ai.lan@demo.rms',     '+84-900-200-014', '1997-05-14', 'Da Nang',
     'Node.js Backend Developer', 'Builds REST APIs with Node.js, Express and MongoDB.', TRUE, 30),
    (91015, 15, 'Mai Bui',    'ai.mai@demo.rms',     '+84-900-200-015', '1996-09-30', 'Ha Noi',
     'Python Data Engineer', 'Designs batch data pipelines with Python, Airflow and Spark.', TRUE, 30),
    (91016, 16, 'Nam Do',     'ai.nam@demo.rms',     '+84-900-200-016', '1995-01-25', 'Ho Chi Minh City',
     'Graphic Designer', 'Brand identity, print layouts and social media visuals.', TRUE, 30),
    (91017, 17, 'Oanh Ly',    'ai.oanh@demo.rms',    '+84-900-200-017', '1994-06-08', 'Can Tho',
     'B2B Sales Executive', 'Five years selling software subscriptions to SMEs. Strong negotiation and CRM pipeline management.', TRUE, 30),
    (91018, 18, 'Phuc Ngo',   'ai.phuc@demo.rms',    '+84-900-200-018', '1996-12-12', 'Ho Chi Minh City',
     'Senior React Developer', 'Builds responsive, accessible web apps with React, TypeScript and Redux, consuming REST APIs.', TRUE, 30),
    (91019, 19, 'Quynh Vu',   'ai.quynh@demo.rms',   '+84-900-200-019', '1999-04-18', 'Ha Noi',
     'Vue.js Frontend Developer', 'Frontend developer building single-page apps with Vue.js, JavaScript, HTML and CSS.', TRUE, 30),
    (91020, 20, 'Son Truong', 'ai.son@demo.rms',     '+84-900-200-020', '1997-08-03', 'Da Nang',
     'React Native Mobile Developer', 'Ships cross-platform mobile apps with React Native and JavaScript.', TRUE, 30),
    -- New candidates
    (91021, 21, 'Tam Huynh',  'ai.tam@demo.rms',     '+84-900-200-021', '1990-02-17', 'Ho Chi Minh City',
     'Senior Backend Engineer (Java, Kotlin)', 'Seven years designing high-throughput payment and lending services with Java, Kotlin, Spring and Kafka. Mentors backend teams and leads system design reviews.', TRUE, 30),
    (91022, 22, 'Uyen Dinh',  'ai.uyen@demo.rms',    '+84-900-200-022', '1998-10-05', 'Ho Chi Minh City',
     'QA Automation Engineer', 'Three years automating web and API tests with Selenium, Java and Postman, integrated into CI/CD pipelines.', TRUE, 30),
    (91023, 23, 'Vinh Lam',   'ai.vinh@demo.rms',    '+84-900-200-023', '1999-06-22', 'Ha Noi',
     'Data Analyst (SQL, Power BI)', 'Two years turning transaction data into dashboards with SQL, Power BI and Python. Building data pipelines with Airflow.', TRUE, 30),
    (91024, 24, 'Xuan Mai',   'full.cv@demo.rms',    '+84-900-200-024', '1995-12-01', 'Ho Chi Minh City',
     'Business Analyst - Banking', 'Business analyst with four years in banking and payments: requirements analysis, user stories, BPMN process models and SQL.', TRUE, 30),
    (91025, 25, 'Yen Chau',   'otw.expiring@demo.rms', '+84-900-200-025', '1998-03-28', 'Ho Chi Minh City',
     'UI/UX Designer', 'UI/UX designer with three years of user research, wireframes and Figma prototypes for web and mobile products.', TRUE, 2),
    (91026, 26, 'Bao Ngo',    'empty.candidate@demo.rms', NULL, NULL, NULL, NULL, NULL, FALSE, 0)
) AS c(id, n, full_name, email, phone, dob, address, headline, summary, otw, otw_days)
ON CONFLICT (id) DO UPDATE SET
    user_id = EXCLUDED.user_id, user_uuid = EXCLUDED.user_uuid, full_name = EXCLUDED.full_name, email = EXCLUDED.email,
    phone = EXCLUDED.phone, date_of_birth = EXCLUDED.date_of_birth, gender = EXCLUDED.gender, address = EXCLUDED.address,
    headline = EXCLUDED.headline, summary = EXCLUDED.summary, open_to_work = EXCLUDED.open_to_work,
    open_to_work_until = EXCLUDED.open_to_work_until, warning_sent_at = NULL, avatar_url = NULL;

-- Child rows are rebuilt so a re-run resets the profiles. Insertion order is kept from the earlier
-- seeds because the matching text lists skills in the order they were stored.
DELETE FROM candidate_db.candidate_skills         WHERE candidate_id BETWEEN 91001 AND 91026;
DELETE FROM candidate_db.candidate_experiences    WHERE candidate_id BETWEEN 91001 AND 91026;
DELETE FROM candidate_db.candidate_educations     WHERE candidate_id BETWEEN 91001 AND 91026;
DELETE FROM candidate_db.candidate_languages      WHERE candidate_id BETWEEN 91001 AND 91026;
DELETE FROM candidate_db.candidate_portfolio_links WHERE candidate_id BETWEEN 91001 AND 91026;
DELETE FROM candidate_db.candidate_certificates   WHERE candidate_id BETWEEN 91001 AND 91026;

INSERT INTO candidate_db.candidate_skills (candidate_id, skill_name, proficiency)
SELECT s.candidate_id, s.skill_name, s.proficiency
FROM (VALUES
    (1,  91001, 'Java', 'ADVANCED'), (2, 91001, 'Spring Boot', 'INTERMEDIATE'), (3, 91001, 'PostgreSQL', 'INTERMEDIATE'), (4, 91001, 'Docker', 'BEGINNER'),
    (5,  91002, 'Java', 'EXPERT'), (6, 91002, 'Spring Boot', 'ADVANCED'), (7, 91002, 'PostgreSQL', 'ADVANCED'),
    (8,  91003, 'React', 'ADVANCED'), (9, 91003, 'JavaScript', 'ADVANCED'), (10, 91003, 'TypeScript', 'INTERMEDIATE'),
    (11, 91004, 'Selenium', 'ADVANCED'), (12, 91004, 'Java', 'INTERMEDIATE'), (13, 91004, 'Postman', 'ADVANCED'),
    (20, 91011, 'Java', 'ADVANCED'), (21, 91011, 'Spring Boot', 'ADVANCED'), (22, 91011, 'PostgreSQL', 'INTERMEDIATE'), (23, 91011, 'REST API', 'ADVANCED'), (24, 91011, 'JUnit', 'INTERMEDIATE'),
    (25, 91012, 'Kotlin', 'ADVANCED'), (26, 91012, 'Java', 'INTERMEDIATE'), (27, 91012, 'Spring', 'INTERMEDIATE'), (28, 91012, 'MySQL', 'INTERMEDIATE'),
    (29, 91013, 'Java', 'BEGINNER'), (30, 91013, 'OOP', 'INTERMEDIATE'), (31, 91013, 'SQL', 'BEGINNER'), (32, 91013, 'Git', 'BEGINNER'),
    (33, 91014, 'Node.js', 'ADVANCED'), (34, 91014, 'Express', 'ADVANCED'), (35, 91014, 'MongoDB', 'INTERMEDIATE'), (36, 91014, 'REST API', 'ADVANCED'),
    (37, 91015, 'Python', 'ADVANCED'), (38, 91015, 'Airflow', 'INTERMEDIATE'), (39, 91015, 'Spark', 'INTERMEDIATE'), (40, 91015, 'SQL', 'ADVANCED'),
    (41, 91016, 'Photoshop', 'EXPERT'), (42, 91016, 'Illustrator', 'EXPERT'), (43, 91016, 'Branding', 'ADVANCED'),
    (44, 91017, 'B2B Sales', 'EXPERT'), (45, 91017, 'Negotiation', 'ADVANCED'), (46, 91017, 'CRM', 'ADVANCED'),
    (47, 91018, 'React', 'EXPERT'), (48, 91018, 'TypeScript', 'ADVANCED'), (49, 91018, 'Redux', 'ADVANCED'), (50, 91018, 'JavaScript', 'EXPERT'), (51, 91018, 'Responsive UI', 'ADVANCED'),
    (52, 91019, 'Vue.js', 'ADVANCED'), (53, 91019, 'JavaScript', 'ADVANCED'), (54, 91019, 'HTML', 'ADVANCED'), (55, 91019, 'CSS', 'ADVANCED'),
    (56, 91020, 'React Native', 'ADVANCED'), (57, 91020, 'JavaScript', 'ADVANCED'), (58, 91020, 'iOS', 'INTERMEDIATE'),
    (60, 91021, 'Java', 'EXPERT'), (61, 91021, 'Kotlin', 'ADVANCED'), (62, 91021, 'Spring', 'EXPERT'), (63, 91021, 'Microservices', 'ADVANCED'), (64, 91021, 'Kafka', 'ADVANCED'), (65, 91021, 'PostgreSQL', 'ADVANCED'),
    (66, 91022, 'Selenium', 'ADVANCED'), (67, 91022, 'Java', 'INTERMEDIATE'), (68, 91022, 'Postman', 'ADVANCED'), (69, 91022, 'CI/CD', 'INTERMEDIATE'), (70, 91022, 'API Testing', 'ADVANCED'),
    (71, 91023, 'SQL', 'ADVANCED'), (72, 91023, 'Power BI', 'ADVANCED'), (73, 91023, 'Python', 'INTERMEDIATE'), (74, 91023, 'Excel', 'ADVANCED'), (75, 91023, 'Airflow', 'BEGINNER'),
    (76, 91024, 'Requirements Analysis', 'EXPERT'), (77, 91024, 'BPMN', 'ADVANCED'), (78, 91024, 'SQL', 'INTERMEDIATE'), (79, 91024, 'Jira', 'ADVANCED'), (80, 91024, 'User Stories', 'ADVANCED'),
    (81, 91025, 'Figma', 'EXPERT'), (82, 91025, 'User Research', 'ADVANCED'), (83, 91025, 'Prototyping', 'ADVANCED'), (84, 91025, 'Wireframing', 'ADVANCED')
) AS s(ord, candidate_id, skill_name, proficiency)
ORDER BY s.ord;

-- Start/end dates relative to today keep years of experience (AI seniority check) stable.
INSERT INTO candidate_db.candidate_experiences (candidate_id, company_name, job_title, start_date, end_date, is_current, description)
SELECT e.candidate_id, e.company_name, e.job_title,
       COALESCE(e.fixed_start::date, (CURRENT_DATE - (e.start_months || ' months')::interval)::date),
       CASE WHEN e.fixed_end IS NOT NULL THEN e.fixed_end::date
            WHEN e.end_months IS NOT NULL THEN (CURRENT_DATE - (e.end_months || ' months')::interval)::date END,
       e.fixed_end IS NULL AND e.end_months IS NULL, e.description
FROM (VALUES
    (1,  91001, 'Lotus Labs',         'Java Developer Intern',    NULL, NULL, '2022-06-01', '2023-06-30', 'Built REST APIs and integration tests.'),
    (2,  91011, 'Saigon Software',    'Backend Developer',        24,   NULL, NULL, NULL, 'Built Spring Boot REST services backed by PostgreSQL.'),
    (3,  91012, 'Hanoi Fintech',      'Backend Developer',        36,   NULL, NULL, NULL, 'Kotlin and Spring microservices for payments.'),
    (4,  91014, 'Danang Startup Hub', 'Backend Developer',        42,   NULL, NULL, NULL, 'Node.js APIs for an e-commerce platform.'),
    (5,  91015, 'Data Insight Co',    'Data Engineer',            60,   NULL, NULL, NULL, 'ETL pipelines and data warehouse modelling.'),
    (6,  91016, 'Creative Studio',    'Graphic Designer',         72,   NULL, NULL, NULL, 'Logos, posters and marketing material.'),
    (7,  91017, 'CloudSoft Vietnam',  'Sales Executive',          60,   NULL, NULL, NULL, 'Managed a portfolio of 60 SME accounts.'),
    (8,  91018, 'Product Labs',       'Senior Frontend Engineer', 72,   NULL, NULL, NULL, 'Led a React and TypeScript design-system rewrite.'),
    (9,  91019, 'Web Agency HN',      'Frontend Developer',       30,   NULL, NULL, NULL, 'Vue.js dashboards for client projects.'),
    (10, 91020, 'Mobile First',       'Mobile Developer',         40,   NULL, NULL, NULL, 'React Native apps for retail clients.'),
    (11, 91021, 'VietPay',            'Senior Backend Engineer',  48,   NULL, NULL, NULL, 'Leads the payment gateway team: Kotlin and Spring services on Kafka, 3,000 transactions per second.'),
    (12, 91021, 'Saigon Software',    'Backend Developer',        84,   48,   NULL, NULL, 'Java and Spring microservices for e-commerce clients.'),
    (13, 91022, 'TestLab Vietnam',    'QA Automation Engineer',   36,   NULL, NULL, NULL, 'Selenium and Postman suites running in Jenkins for banking apps.'),
    (14, 91023, 'Retail Insights',    'Data Analyst',             26,   NULL, NULL, NULL, 'Sales dashboards in Power BI and SQL reports for 120 stores.'),
    (15, 91024, 'Bank Digital Lab',   'Business Analyst',         48,   NULL, NULL, NULL, 'Requirements and BPMN models for mobile banking and card payments.'),
    (16, 91025, 'Pixel Studio',       'UI/UX Designer',           36,   NULL, NULL, NULL, 'Research, wireframes and Figma prototypes for fintech and e-commerce apps.')
) AS e(ord, candidate_id, company_name, job_title, start_months, end_months, fixed_start, fixed_end, description)
ORDER BY e.ord;

INSERT INTO candidate_db.candidate_educations (candidate_id, school_name, degree, field_of_study, start_date, end_date, description)
SELECT e.candidate_id, e.school, e.degree, e.field, e.start_date::date, e.end_date::date, e.description
FROM (VALUES
    (1, 91001, 'Ho Chi Minh City University of Technology', 'Bachelor', 'Computer Science', '2016-09-01', '2020-06-30', 'Software engineering program'),
    (2, 91011, 'University of Science HCMC', 'Bachelor', 'Software Engineering', '2017-09-01', '2021-06-30', NULL),
    (3, 91013, 'Ho Chi Minh City University of Technology', 'Bachelor', 'Computer Science', '2019-09-01', '2024-06-30', 'Final project: Java web app'),
    (4, 91015, 'Hanoi University of Science and Technology', 'Bachelor', 'Data Science', '2014-09-01', '2018-06-30', NULL),
    (5, 91016, 'University of Fine Arts', 'Bachelor', 'Graphic Design', '2013-09-01', '2017-06-30', NULL),
    (6, 91017, 'Foreign Trade University', 'Bachelor', 'Business Administration', '2012-09-01', '2016-06-30', NULL),
    (7, 91021, 'Ho Chi Minh City University of Technology', 'Bachelor', 'Computer Science', '2008-09-01', '2012-06-30', NULL),
    (8, 91022, 'University of Information Technology', 'Bachelor', 'Software Engineering', '2016-09-01', '2020-06-30', NULL),
    (9, 91023, 'National Economics University', 'Bachelor', 'Business Statistics', '2017-09-01', '2021-06-30', NULL),
    (10, 91024, 'Banking Academy', 'Bachelor', 'Management Information Systems', '2013-09-01', '2017-06-30', NULL),
    (11, 91025, 'University of Architecture HCMC', 'Bachelor', 'Interaction Design', '2016-09-01', '2020-06-30', NULL)
) AS e(ord, candidate_id, school, degree, field, start_date, end_date, description)
ORDER BY e.ord;

-- Languages, portfolio links and certificates are not part of the AI matching text.
INSERT INTO candidate_db.candidate_languages (candidate_id, language, proficiency)
SELECT c.id, 'Vietnamese', 'NATIVE' FROM generate_series(91001, 91025) AS c(id) WHERE c.id NOT BETWEEN 91005 AND 91010
UNION ALL
SELECT l.candidate_id, 'English', l.level FROM (VALUES
    (91001, 'UPPER_INTERMEDIATE'), (91002, 'INTERMEDIATE'), (91003, 'UPPER_INTERMEDIATE'), (91004, 'INTERMEDIATE'),
    (91011, 'INTERMEDIATE'), (91012, 'UPPER_INTERMEDIATE'), (91015, 'ADVANCED'), (91017, 'ADVANCED'), (91018, 'ADVANCED'),
    (91021, 'ADVANCED'), (91022, 'INTERMEDIATE'), (91023, 'INTERMEDIATE'), (91024, 'ADVANCED'), (91025, 'UPPER_INTERMEDIATE')
) AS l(candidate_id, level)
UNION ALL
SELECT 91024, 'Japanese', 'BEGINNER';

INSERT INTO candidate_db.candidate_portfolio_links (candidate_id, title, url) VALUES
    (91001, 'GitHub', 'https://github.com/example'),
    (91011, 'GitHub', 'https://github.com/example-giang'),
    (91016, 'Behance', 'https://www.behance.net/example-nam'),
    (91018, 'Portfolio', 'https://example.com/phuc'),
    (91021, 'GitHub', 'https://github.com/example-tam'),
    (91025, 'Dribbble', 'https://dribbble.com/example-yen'),
    (91025, 'Case study', 'https://example.com/yen/case-study');

INSERT INTO candidate_db.candidate_certificates (candidate_id, name, issued_by, issued_date, expiry_date, credential_url) VALUES
    (91021, 'Oracle Certified Professional, Java SE 17 Developer', 'Oracle', CURRENT_DATE - 400, NULL, 'https://example.com/cert/ocp'),
    (91022, 'ISTQB Certified Tester Foundation Level', 'ISTQB', CURRENT_DATE - 700, NULL, NULL),
    (91023, 'Microsoft Certified: Power BI Data Analyst Associate', 'Microsoft', CURRENT_DATE - 200, CURRENT_DATE + 165, NULL),
    (91024, 'IIBA Certificate in Business Analysis (CCBA)', 'IIBA', CURRENT_DATE - 300, CURRENT_DATE + 800, NULL),
    (91015, 'Google Cloud Professional Data Engineer', 'Google Cloud', CURRENT_DATE - 900, CURRENT_DATE - 170, NULL);

-- CVs: one default CV per candidate (id = candidate id). full.cv@demo.rms has 3 (the upload limit);
-- empty.candidate@demo.rms has none. seed-full.ps1 uploads a PDF for every object_key below.
DELETE FROM candidate_db.candidate_cvs
WHERE candidate_id BETWEEN 91001 AND 91026
  AND id NOT IN (SELECT generate_series(91001, 91025)) AND id NOT IN (92024, 93024);
INSERT INTO candidate_db.candidate_cvs (id, candidate_id, file_name, object_key, file_size, content_type, is_default, uploaded_at)
SELECT v.id, v.candidate_id, v.file_name, 'candidates/' || v.candidate_id || '/cvs/' || v.file_name, 593, 'application/pdf',
       v.is_default, NOW() - (v.days || ' days')::interval
FROM (
    -- Each CV is a real PDF generated from the profile by infra/minio/generate-cvs.py (Giang_Vo_CV.pdf).
    SELECT c.id, c.id AS candidate_id, replace(c.full_name, ' ', '_') || '_CV.pdf' AS file_name, TRUE AS is_default, 60 AS days
    FROM candidate_db.candidates c WHERE c.id BETWEEN 91001 AND 91023 AND c.id NOT BETWEEN 91005 AND 91010
    UNION ALL VALUES
        (91024::bigint, 91024::bigint, 'Xuan_Mai_CV_BA.pdf', TRUE,  90),
        (92024, 91024, 'Xuan_Mai_CV_Product_Owner.pdf',     FALSE, 40),
        (93024, 91024, 'Xuan_Mai_CV_English.pdf',           FALSE, 10),
        (91025, 91025, 'Yen_Chau_Portfolio_CV.pdf',         TRUE,  20)
) AS v(id, candidate_id, file_name, is_default, days)
ON CONFLICT (id) DO UPDATE SET
    candidate_id = EXCLUDED.candidate_id, file_name = EXCLUDED.file_name, object_key = EXCLUDED.object_key,
    file_size = EXCLUDED.file_size, content_type = EXCLUDED.content_type, is_default = EXCLUDED.is_default,
    uploaded_at = EXCLUDED.uploaded_at;

-- =====================================================================================
-- 4. Jobs
-- =====================================================================================
INSERT INTO job_db.job_categories (name, slug) VALUES
    ('Demo Engineering', 'demo-engineering'), ('Demo Product', 'demo-product'), ('Demo Data', 'demo-data'),
    ('Demo Quality', 'demo-quality'), ('Demo Business', 'demo-business'), ('Demo Design', 'demo-design'),
    ('Demo Retail', 'demo-retail')
ON CONFLICT (slug) DO NOTHING;

-- t: tenant/company (1 Demo Technology Group, 2 Saigon Fintech, 3 Mekong Digital, 4 Hanoi Retail Tech).
-- pub = days since publishing (NULL = never published), exp = days until expiry (negative = expired),
-- closed = days since closing. Texts of 91001-91005 and 91101-91121 are unchanged (AI note).
CREATE TEMP TABLE seed_job ON COMMIT DROP AS
SELECT * FROM (VALUES
    (91001, 1, 2,   'demo-engineering', 'Junior Java Developer',
     'Build and maintain recruitment platform services with an experienced engineering team.',
     'Java, Spring Boot, REST APIs, SQL, and basic testing experience.',
     'Mentorship, flexible work, and annual learning budget.', 'Ho Chi Minh City', 18000000, 28000000,
     'FULL_TIME', 'JUNIOR', 'HYBRID', 2, 'PUBLISHED', 35, 28, NULL),
    (91002, 1, 2,   'demo-engineering', 'Senior Backend Engineer',
     'Own service design and help deliver reliable backend systems.',
     'Java, Spring, PostgreSQL, distributed systems, and code review experience.',
     'Health insurance, hybrid work, and technical growth plan.', 'Ha Noi', 40000000, 60000000,
     'FULL_TIME', 'SENIOR', 'REMOTE', 1, 'PENDING_APPROVAL', NULL, 30, NULL),
    (91003, 1, 2,   'demo-product', 'Product Analyst Intern',
     'Support product discovery with research, metrics, and clear documentation.',
     'Analytical thinking, spreadsheets, and interest in digital products.',
     'Mentoring and a chance to work with product teams.', 'Da Nang', 6000000, 9000000,
     'INTERNSHIP', 'INTERN', 'ONSITE', 1, 'DRAFT', NULL, 30, NULL),
    (91004, 1, 2,   'demo-engineering', 'Frontend React Developer',
     'Create accessible user experiences for the recruitment portal.',
     'React, JavaScript or TypeScript, REST APIs, and responsive UI experience.',
     'Flexible hours and a collaborative product team.', 'Remote', 20000000, 35000000,
     'FULL_TIME', 'MID', 'REMOTE', 2, 'PUBLISHED', 20, 29, NULL),
    (91005, 1, 2,   'demo-product', 'Product Data Analyst',
     'Analyze product usage and communicate insights to product teams.',
     'SQL, dashboards, analytical thinking, and clear communication.',
     'Flexible work and learning budget.', 'Ho Chi Minh City', 16000000, 26000000,
     'FULL_TIME', 'JUNIOR', 'HYBRID', 1, 'CLOSED', 40, -5, 5),
    (91101, 1, 2,   'demo-engineering', 'Java Spring Boot Developer',
     'Develop and operate microservices for our HR platform with a cross-functional squad.',
     'Java, Spring Boot, PostgreSQL, Docker and REST API design. Kafka is a plus.', NULL,
     'Ho Chi Minh City', 25000000, 40000000, 'FULL_TIME', 'MID', 'HYBRID', 1, 'PUBLISHED', 20, 30, NULL),
    (91102, 1, 2,   'demo-engineering', 'Backend Engineer (Node.js)',
     'Build APIs and integrations that power our customer-facing products.',
     'Node.js, Express, MongoDB, REST APIs and automated testing.', NULL,
     'Da Nang', 22000000, 38000000, 'FULL_TIME', 'MID', 'REMOTE', 1, 'PUBLISHED', 3, 30, NULL),
    (91103, 1, 2,   'demo-quality', 'QA Automation Engineer',
     'Own test automation and release quality for web and API products.',
     'Selenium, Java or Python test frameworks, Postman, API testing and CI/CD pipelines.', NULL,
     'Ho Chi Minh City', 20000000, 32000000, 'FULL_TIME', 'MID', 'HYBRID', 1, 'PUBLISHED', 15, 30, NULL),
    (91104, 1, 2,   'demo-engineering', 'DevOps Engineer',
     'Run our cloud infrastructure and make deployments fast and safe.',
     'Docker, Kubernetes, AWS, Terraform, CI/CD and Linux administration. 5+ years of experience.', NULL,
     'Remote', 45000000, 65000000, 'FULL_TIME', 'SENIOR', 'REMOTE', 1, 'PUBLISHED', 3, 30, NULL),
    (91105, 1, 2,   'demo-design', 'UI/UX Designer',
     'Design intuitive flows for recruiters and candidates, from research to high-fidelity prototypes.',
     'Figma, user research, wireframing, prototyping and design systems.', NULL,
     'Ho Chi Minh City', 18000000, 30000000, 'FULL_TIME', 'MID', 'HYBRID', 1, 'PUBLISHED', 12, 30, NULL),
    (91106, 1, 2,   'demo-engineering', 'Lập trình viên Java (Junior)',
     'Tham gia phát triển hệ thống quản lý tuyển dụng cùng đội ngũ kỹ sư giàu kinh nghiệm.',
     'Có kiến thức Java, Spring Boot, MySQL hoặc PostgreSQL, REST API. Ưu tiên ứng viên đã thực tập.', NULL,
     'Ho Chi Minh City', 15000000, 22000000, 'FULL_TIME', 'JUNIOR', 'ONSITE', 1, 'PUBLISHED', 3, 30, NULL),
    (91107, 2, 101, 'demo-engineering', 'Senior Java Backend Engineer',
     'Lead the design of high-throughput payment services.',
     'Java, Spring, microservices, Kafka, PostgreSQL and system design. 5+ years building backend systems.', NULL,
     'Ho Chi Minh City', 50000000, 75000000, 'FULL_TIME', 'SENIOR', 'HYBRID', 1, 'PUBLISHED', 25, 30, NULL),
    (91108, 2, 101, 'demo-data', 'Data Engineer',
     'Build reliable data pipelines for risk and finance analytics.',
     'Python, Airflow, Spark, SQL and data warehouse modelling.', NULL,
     'Ha Noi', 30000000, 50000000, 'FULL_TIME', 'MID', 'HYBRID', 1, 'PUBLISHED', 30, 30, NULL),
    (91109, 2, 101, 'demo-data', 'Data Analyst',
     'Turn product and transaction data into insights for business teams.',
     'SQL, Excel, Power BI or Tableau, and basic Python.', NULL,
     'Ha Noi', 15000000, 25000000, 'FULL_TIME', 'JUNIOR', 'ONSITE', 1, 'PUBLISHED', 35, 30, NULL),
    (91110, 2, 101, 'demo-engineering', 'Mobile Developer (React Native)',
     'Ship our consumer wallet app on iOS and Android.',
     'React Native, JavaScript or TypeScript, mobile app publishing and REST APIs.', NULL,
     'Ho Chi Minh City', 25000000, 42000000, 'FULL_TIME', 'MID', 'HYBRID', 1, 'PUBLISHED', 50, 30, NULL),
    (91111, 2, 101, 'demo-business', 'Business Analyst',
     'Translate business needs into clear requirements for payment products.',
     'Requirements analysis, user stories, BPMN, SQL and Jira. Banking domain knowledge is a plus.', NULL,
     'Ho Chi Minh City', 22000000, 35000000, 'FULL_TIME', 'MID', 'ONSITE', 1, 'PUBLISHED', 14, 30, NULL),
    (91112, 2, 101, 'demo-business', 'Chuyên viên kinh doanh phần mềm B2B',
     'Phát triển khách hàng doanh nghiệp cho giải pháp thanh toán số.',
     'Kinh nghiệm bán hàng B2B, đàm phán, quản lý khách hàng trên CRM. Ưu tiên lĩnh vực phần mềm.', NULL,
     'Can Tho', 15000000, 30000000, 'FULL_TIME', 'MID', 'ONSITE', 1, 'PUBLISHED', 3, 30, NULL),
    (91113, 2, 101, 'demo-engineering', 'Kotlin Backend Developer',
     'Build lending services on a modern Kotlin and Spring stack.',
     'Kotlin, Spring, MySQL, RabbitMQ and microservices.', NULL,
     'Ha Noi', 28000000, 45000000, 'FULL_TIME', 'MID', 'HYBRID', 1, 'PUBLISHED', 3, 30, NULL),
    (91114, 3, 102, 'demo-engineering', 'Frontend Developer (Vue.js)',
     'Build dashboards and client web apps.',
     'Vue.js, JavaScript, HTML, CSS and responsive design.', NULL,
     'Ha Noi', 15000000, 25000000, 'FULL_TIME', 'JUNIOR', 'HYBRID', 1, 'PUBLISHED', 3, 30, NULL),
    (91115, 3, 102, 'demo-engineering', 'Senior Frontend Engineer (React)',
     'Lead frontend architecture for our product studio.',
     'React, TypeScript, Redux, Next.js, testing and mentoring. 5+ years of frontend experience.', NULL,
     'Ho Chi Minh City', 45000000, 65000000, 'FULL_TIME', 'SENIOR', 'REMOTE', 1, 'PUBLISHED', 3, 30, NULL),
    (91116, 3, 102, 'demo-engineering', 'Lập trình viên Frontend React',
     'Xây dựng giao diện web cho các sản phẩm thương mại điện tử.',
     'Thành thạo React, JavaScript, TypeScript, HTML, CSS. Biết làm việc với REST API.', NULL,
     'Ho Chi Minh City', 20000000, 35000000, 'FULL_TIME', 'MID', 'HYBRID', 1, 'PUBLISHED', 8, 30, NULL),
    (91117, 3, 102, 'demo-design', 'Graphic Designer',
     'Create brand and marketing visuals for our clients.',
     'Photoshop, Illustrator, branding, typography and print layout.', NULL,
     'Ho Chi Minh City', 14000000, 24000000, 'FULL_TIME', 'MID', 'ONSITE', 1, 'PUBLISHED', 10, 30, NULL),
    (91118, 3, 102, 'demo-business', 'Digital Marketing Executive',
     'Plan and run digital campaigns for client brands.',
     'SEO, Google Ads, Facebook Ads, content marketing and analytics.', NULL,
     'Ho Chi Minh City', 12000000, 20000000, 'FULL_TIME', 'JUNIOR', 'HYBRID', 1, 'PUBLISHED', 3, 30, NULL),
    (91119, 3, 102, 'demo-data', 'Machine Learning Engineer',
     'Build NLP models that match candidates to jobs.',
     'Python, PyTorch, NLP, transformers and SQL.', NULL,
     'Remote', 35000000, 55000000, 'FULL_TIME', 'MID', 'REMOTE', 1, 'PUBLISHED', 3, 30, NULL),
    (91120, 3, 102, 'demo-engineering', 'Fresher Software Engineer',
     'Graduate programme with mentoring on real client projects.',
     'Computer science degree, Java or C#, OOP, SQL and Git basics.', NULL,
     'Ho Chi Minh City', 9000000, 14000000, 'FULL_TIME', 'INTERN', 'ONSITE', 1, 'PUBLISHED', 3, 30, NULL),
    -- Published but past its deadline: the job scheduler closes it shortly after rms-job starts.
    (91121, 1, 2,   'demo-engineering', 'Java Developer (expired posting)',
     'This posting has passed its expiry date and must not be recommended.',
     'Java, Spring Boot, PostgreSQL.', NULL,
     'Ho Chi Minh City', 20000000, 30000000, 'FULL_TIME', 'JUNIOR', 'ONSITE', 1, 'PUBLISHED', 31, -1, NULL),
    -- New: drafts, approval queue, closed jobs with history, the suspended tenant's jobs
    (91122, 2, 103, 'demo-quality', 'QA Engineer (Manual & API)',
     'Test payment flows end to end before every release.',
     'Manual testing, API testing with Postman, test case design. ISTQB is a plus.', NULL,
     'Ho Chi Minh City', 14000000, 22000000, 'FULL_TIME', 'JUNIOR', 'ONSITE', 2, 'DRAFT', NULL, 30, NULL),
    (91123, 2, 103, 'demo-business', 'Product Owner - Payments',
     'Own the roadmap of our merchant payment products.',
     'Product ownership in fintech, backlog management, stakeholder communication. 5+ years.', NULL,
     'Ho Chi Minh City', 45000000, 70000000, 'FULL_TIME', 'SENIOR', 'HYBRID', 1, 'PENDING_APPROVAL', NULL, 30, NULL),
    (91124, 2, 101, 'demo-data', 'Risk Data Scientist',
     'Build credit-risk models for our lending products.',
     'Python, SQL, statistics, machine learning for credit scoring.', NULL,
     'Ha Noi', 35000000, 55000000, 'FULL_TIME', 'MID', 'HYBRID', 1, 'CLOSED', 60, -10, 10),
    (91125, 3, 104, 'demo-business', 'Content Writer (Tiếng Việt)',
     'Viết nội dung cho blog, mạng xã hội và website của khách hàng.',
     'Viết tiếng Việt tốt, SEO cơ bản, có portfolio bài viết.', NULL,
     'Remote', 10000000, 16000000, 'PART_TIME', 'JUNIOR', 'REMOTE', 1, 'DRAFT', NULL, 30, NULL),
    -- Sent back by HR (see job_status_history) because the salary is missing.
    (91126, 3, 104, 'demo-business', 'Project Manager',
     'Run client projects from kickoff to delivery.',
     'Agile delivery, client communication, risk management.', NULL,
     'Ho Chi Minh City', NULL, NULL, 'FULL_TIME', 'SENIOR', 'ONSITE', 1, 'DRAFT', NULL, 30, NULL),
    (91127, 3, 104, 'demo-engineering', 'Flutter Mobile Developer',
     'Build cross-platform apps for retail and logistics clients.',
     'Flutter, Dart, REST APIs, publishing to App Store and Google Play.', NULL,
     'Ho Chi Minh City', 22000000, 38000000, 'FULL_TIME', 'MID', 'HYBRID', 1, 'PENDING_APPROVAL', NULL, 30, NULL),
    (91128, 4, 105, 'demo-retail', 'Store Operations Supervisor',
     'Supervise operations of our partner stores in Ha Noi.',
     'Retail operations, staff scheduling, inventory control.', NULL,
     'Ha Noi', 12000000, 18000000, 'FULL_TIME', 'MID', 'ONSITE', 1, 'CLOSED', 45, -15, 15),
    (91129, 4, 105, 'demo-retail', 'Retail Data Analyst',
     'Analyse store sales and stock data.',
     'SQL, Excel, retail KPIs.', NULL,
     'Ha Noi', 14000000, 22000000, 'FULL_TIME', 'JUNIOR', 'ONSITE', 1, 'DRAFT', NULL, 30, NULL)
) AS j(id, t, recruiter_n, category, title, description, requirements, benefits, location, salary_min, salary_max,
       employment_type, experience_level, work_type, vacancies, status, pub, exp, closed);

INSERT INTO job_db.jobs
    (id, company_name, category_id, tenant_id, recruiter_id, title, description, requirements, benefits,
     location, salary_min, salary_max, salary_currency, employment_type, experience_level, work_type, vacancies,
     status, published_at, expires_at, closed_at, created_by, created_at)
SELECT j.id, t.name, (SELECT id FROM job_db.job_categories WHERE slug = j.category), t.id,
       pg_temp.uid(j.recruiter_n), j.title, j.description, j.requirements,
       COALESCE(j.benefits, 'Competitive salary, health insurance and learning budget.'),
       j.location, j.salary_min, j.salary_max, 'VND', j.employment_type, j.experience_level, j.work_type, j.vacancies,
       j.status,
       CASE WHEN j.pub IS NOT NULL THEN (NOW() - (j.pub || ' days')::interval)::timestamp END,
       (NOW() + (j.exp || ' days')::interval)::timestamp,
       CASE WHEN j.closed IS NOT NULL THEN (NOW() - (j.closed || ' days')::interval)::timestamp END,
       91002, (NOW() - (COALESCE(j.pub, 2) + 2 || ' days')::interval)::timestamp
FROM seed_job j JOIN iam_db.tenants t ON t.id = pg_temp.tid(j.t)
ON CONFLICT (id) DO UPDATE SET
    company_name = EXCLUDED.company_name, category_id = EXCLUDED.category_id,
    tenant_id = EXCLUDED.tenant_id, recruiter_id = EXCLUDED.recruiter_id, title = EXCLUDED.title,
    description = EXCLUDED.description, requirements = EXCLUDED.requirements, benefits = EXCLUDED.benefits,
    location = EXCLUDED.location, salary_min = EXCLUDED.salary_min, salary_max = EXCLUDED.salary_max,
    salary_currency = EXCLUDED.salary_currency, employment_type = EXCLUDED.employment_type,
    experience_level = EXCLUDED.experience_level, work_type = EXCLUDED.work_type, vacancies = EXCLUDED.vacancies,
    status = EXCLUDED.status, published_at = EXCLUDED.published_at, expires_at = EXCLUDED.expires_at,
    closed_at = EXCLUDED.closed_at, created_by = EXCLUDED.created_by, created_at = EXCLUDED.created_at;

DELETE FROM job_db.job_skills WHERE job_id IN (SELECT id FROM seed_job);
INSERT INTO job_db.job_skills (job_id, skill)
SELECT s.job_id, trim(skill)
FROM (VALUES
    (91001, 'Java,Spring Boot,PostgreSQL'),
    (91004, 'React,JavaScript,TypeScript'),
    (91101, 'Java,Spring Boot,PostgreSQL,Docker,Kafka'),
    (91102, 'Node.js,Express,MongoDB,REST API'),
    (91103, 'Selenium,Java,Postman,CI/CD'),
    (91104, 'Docker,Kubernetes,AWS,Terraform,CI/CD'),
    (91105, 'Figma,User Research,Prototyping'),
    (91106, 'Java,Spring Boot,MySQL'),
    (91107, 'Java,Spring,Microservices,Kafka,PostgreSQL'),
    (91108, 'Python,Airflow,Spark,SQL'),
    (91109, 'SQL,Excel,Power BI,Python'),
    (91110, 'React Native,JavaScript,TypeScript'),
    (91111, 'Requirements Analysis,BPMN,SQL,Jira'),
    (91112, 'B2B Sales,CRM,Negotiation'),
    (91113, 'Kotlin,Spring,MySQL,RabbitMQ'),
    (91114, 'Vue.js,JavaScript,HTML,CSS'),
    (91115, 'React,TypeScript,Redux,Next.js'),
    (91116, 'React,JavaScript,TypeScript'),
    (91117, 'Photoshop,Illustrator,Branding'),
    (91118, 'SEO,Google Ads,Content Marketing'),
    (91119, 'Python,PyTorch,NLP,SQL'),
    (91120, 'Java,OOP,SQL,Git'),
    (91121, 'Java,Spring Boot,PostgreSQL'),
    (91122, 'Manual Testing,Postman,Test Case Design'),
    (91123, 'Product Management,Scrum,Fintech'),
    (91124, 'Python,SQL,Machine Learning,Statistics'),
    (91125, 'Copywriting,SEO'),
    (91126, 'Agile,Project Management'),
    (91127, 'Flutter,Dart,REST API'),
    (91128, 'Retail Operations,Inventory'),
    (91129, 'SQL,Excel')
) AS s(job_id, skills), unnest(string_to_array(s.skills, ',')) AS skill;

DELETE FROM job_db.job_tags WHERE job_id IN (SELECT id FROM seed_job);
INSERT INTO job_db.job_tags (job_id, tag)
SELECT s.job_id, trim(tag)
FROM (VALUES
    (91001, 'Backend,Demo data'), (91004, 'Frontend,Remote'), (91101, 'Backend,Microservices'),
    (91103, 'QA,Automation'), (91104, 'DevOps,Remote'), (91105, 'Design'), (91106, 'Backend,Fresher-friendly'),
    (91107, 'Backend,Fintech'), (91108, 'Data,Fintech'), (91109, 'Data'), (91110, 'Mobile'),
    (91111, 'Business Analysis,Banking'), (91115, 'Frontend,Remote'), (91117, 'Design'), (91119, 'AI,Remote'),
    (91120, 'Fresher-friendly'), (91124, 'Data,AI')
) AS s(job_id, tags), unnest(string_to_array(s.tags, ',')) AS tag;

-- Status history follows the real approval flow: DRAFT -> PENDING_APPROVAL -> PUBLISHED -> CLOSED.
DELETE FROM job_db.job_status_history WHERE job_id IN (SELECT id FROM seed_job);
INSERT INTO job_db.job_status_history (job_id, from_status, to_status, changed_by, note, changed_at)
SELECT h.job_id, h.from_status, h.to_status, 91002, h.note, h.changed_at
FROM (
    SELECT j.id AS job_id, NULL AS from_status, 'DRAFT' AS to_status, 'Tạo tin' AS note,
           (NOW() - (COALESCE(j.pub, 2) + 2 || ' days')::interval)::timestamp AS changed_at
    FROM seed_job j
    UNION ALL
    SELECT j.id, 'DRAFT', 'PENDING_APPROVAL', 'Gửi duyệt', (NOW() - (COALESCE(j.pub, 0) + 1 || ' days')::interval)::timestamp
    FROM seed_job j WHERE j.status <> 'DRAFT' OR j.id = 91126
    UNION ALL
    SELECT j.id, 'PENDING_APPROVAL', 'PUBLISHED', 'HR duyệt đăng tin', (NOW() - (j.pub || ' days')::interval)::timestamp
    FROM seed_job j WHERE j.status IN ('PUBLISHED', 'CLOSED')
    UNION ALL
    SELECT j.id, 'PUBLISHED', 'CLOSED', 'Đã tuyển đủ / hết hạn', (NOW() - (j.closed || ' days')::interval)::timestamp
    FROM seed_job j WHERE j.status = 'CLOSED'
    UNION ALL
    SELECT 91126, 'PENDING_APPROVAL', 'DRAFT', 'Bổ sung mức lương và số năm kinh nghiệm yêu cầu', (NOW() - INTERVAL '12 hours')::timestamp
) AS h;

INSERT INTO job_db.audit_logs (id, tenant_id, actor_id, action_type, entity_type, entity_id, before_state, after_state, created_at)
VALUES
    ('c0000000-0000-4000-8000-000000000002', pg_temp.tid(1), pg_temp.uid(2), 'JOB_CREATED', 'JOB', '91001',
     NULL, '{"title":"Junior Java Developer","status":"PUBLISHED"}', NOW() - INTERVAL '37 days'),
    ('c0000000-0000-4000-8000-000000000007', pg_temp.tid(3), pg_temp.uid(102), 'JOB_STATUS_CHANGED', 'JOB', '91126',
     '{"status":"PENDING_APPROVAL"}', '{"status":"DRAFT","note":"Bổ sung mức lương và số năm kinh nghiệm yêu cầu"}', NOW() - INTERVAL '12 hours'),
    ('c0000000-0000-4000-8000-000000000008', pg_temp.tid(2), pg_temp.uid(101), 'JOB_STATUS_CHANGED', 'JOB', '91124',
     '{"status":"PUBLISHED"}', '{"status":"CLOSED"}', NOW() - INTERVAL '10 days')
ON CONFLICT (id) DO NOTHING;

-- =====================================================================================
-- 5. ATS: reset the demo tenants' recruitment data, then rebuild it
-- =====================================================================================
DELETE FROM offer_db.audit_logs        WHERE tenant_id IN (pg_temp.tid(1), pg_temp.tid(2), pg_temp.tid(3), pg_temp.tid(4));
DELETE FROM offer_db.offers            WHERE tenant_id IN (pg_temp.tid(1), pg_temp.tid(2), pg_temp.tid(3), pg_temp.tid(4));
DELETE FROM interview_db.interviews    WHERE tenant_id IN (pg_temp.tid(1), pg_temp.tid(2), pg_temp.tid(3), pg_temp.tid(4));
DELETE FROM ats_db.notifications       WHERE tenant_id IN (pg_temp.tid(1), pg_temp.tid(2), pg_temp.tid(3), pg_temp.tid(4));
DELETE FROM ats_db.application_stage_history WHERE application_id IN
    (SELECT id FROM ats_db.applications WHERE tenant_id IN (pg_temp.tid(1), pg_temp.tid(2), pg_temp.tid(3), pg_temp.tid(4)));
DELETE FROM ats_db.applications        WHERE tenant_id IN (pg_temp.tid(1), pg_temp.tid(2), pg_temp.tid(3), pg_temp.tid(4));
DELETE FROM ats_db.pipeline_stages     WHERE tenant_id IN (pg_temp.tid(1), pg_temp.tid(2), pg_temp.tid(3), pg_temp.tid(4));

-- One row per application. path = the stages it went through (1 New, 2 Screening, 3 Interviewing,
-- 4 Offered, 5 Hired, 6 Rejected); the last element is the current stage. days = days since applying;
-- the stage changes are spread evenly between then and now. Stage history, notifications and audit
-- rows are generated from this table, so they always agree with it.
CREATE TEMP TABLE seed_app ON COMMIT DROP AS
SELECT a.id::uuid AS id, a.job, a.cand, a.cv, a.path::int[] AS path, a.status, a.days, a.letter, a.reason
FROM (VALUES
    -- Junior Java Developer (91001, Demo Technology Group): AI ranking set + offer / hire stories
    ('50000000-0000-4000-8000-000000000001', 91001, 91001, 91001, '{1,2}',       'ACTIVE',    5,  'I have hands-on experience with Java and Spring Boot.', NULL),
    ('50000000-0000-4000-8000-000000000002', 91001, 91002, 91002, '{1,2,3,4}',   'ACTIVE',    12, 'I would welcome the opportunity to discuss my backend experience.', NULL),
    ('50000000-0000-4000-8000-000000000006', 91001, 91004, 91004, '{1,2,3,4,5}', 'HIRED',     30, 'My quality engineering experience has prepared me to contribute to the team.', NULL),
    ('d0000000-0000-4000-8000-000000000001', 91001, 91011, 91011, '{1}',         'ACTIVE',    1,  'Two years of Spring Boot APIs in production.', NULL),
    ('d0000000-0000-4000-8000-000000000002', 91001, 91012, 91012, '{1,2}',       'ACTIVE',    2,  'Kotlin/Java backend developer keen to join.', NULL),
    ('d0000000-0000-4000-8000-000000000003', 91001, 91013, 91013, '{1}',         'ACTIVE',    1,  'Fresh graduate eager to learn Java.', NULL),
    ('d0000000-0000-4000-8000-000000000004', 91001, 91014, 91014, '{1}',         'ACTIVE',    3,  'Backend experience with Node.js.', NULL),
    ('d0000000-0000-4000-8000-000000000005', 91001, 91015, 91015, '{1}',         'ACTIVE',    2,  'Strong SQL and data background.', NULL),
    ('d0000000-0000-4000-8000-000000000006', 91001, 91016, 91016, '{1}',         'ACTIVE',    1,  'Looking for a career change.', NULL),
    ('d0000000-0000-4000-8000-000000000007', 91001, 91017, 91017, '{1}',         'ACTIVE',    4,  'I know the software market well.', NULL),
    -- Frontend React Developer (91004)
    ('50000000-0000-4000-8000-000000000003', 91004, 91003, 91003, '{1,2,3}',     'ACTIVE',    6,  'My React projects focus on accessible, responsive UI.', NULL),
    ('50000000-0000-4000-8000-000000000004', 91004, 91004, 91004, '{1,2,6}',     'REJECTED',  8,  'I have built automated browser and API test suites.', 'Vị trí cần kinh nghiệm frontend sâu hơn.'),
    ('50000000-0000-4000-8000-000000000005', 91004, 91001, 91001, '{1}',         'WITHDRAWN', 7,  'I am also interested in frontend roles.', NULL),
    ('d0000000-0000-4000-8000-000000000011', 91004, 91018, 91018, '{1,2}',       'ACTIVE',    2,  'Senior React and TypeScript engineer.', NULL),
    ('d0000000-0000-4000-8000-000000000012', 91004, 91019, 91019, '{1}',         'ACTIVE',    1,  'Vue developer happy to work in React.', NULL),
    ('d0000000-0000-4000-8000-000000000013', 91004, 91020, 91020, '{1}',         'ACTIVE',    3,  'React Native background.', NULL),
    ('d0000000-0000-4000-8000-000000000014', 91004, 91016, 91016, '{1}',         'ACTIVE',    1,  'Designer with an eye for UI.', NULL),
    ('d0000000-0000-4000-8000-000000000015', 91004, 91014, 91014, '{1}',         'ACTIVE',    2,  'Full-stack curious, Node.js today.', NULL),
    ('d0000000-0000-4000-8000-000000000016', 91004, 91017, 91017, '{1}',         'ACTIVE',    5,  'Interested in tech roles.', NULL),
    -- Other Demo Technology Group jobs
    ('f0000000-0000-4000-8000-000000000001', 91103, 91022, 91022, '{1,2,3}',     'ACTIVE',    9,  'Three years of Selenium and Postman automation in CI.', NULL),
    ('f0000000-0000-4000-8000-000000000003', 91103, 91013, 91013, '{1,6}',       'REJECTED',  7,  'I want to start a career in testing.', 'Chưa có kinh nghiệm kiểm thử tự động.'),
    ('f0000000-0000-4000-8000-000000000004', 91105, 91025, 91025, '{1,2}',       'ACTIVE',    4,  'My portfolio shows research-driven fintech designs.', NULL),
    ('f0000000-0000-4000-8000-000000000005', 91105, 91016, 91016, '{1,2,3}',     'ACTIVE',    8,  'Moving from graphic design into product design.', NULL),
    ('f0000000-0000-4000-8000-000000000006', 91101, 91021, 91021, '{1,2,3,4}',   'ACTIVE',    14, 'Seven years of Spring microservices, happy to mentor.', NULL),
    ('f0000000-0000-4000-8000-000000000007', 91101, 91013, 91013, '{1}',         'ACTIVE',    2,  'Eager to grow as a Spring Boot developer.', NULL),
    -- Saigon Fintech
    ('f0000000-0000-4000-8000-000000000008', 91107, 91021, 91021, '{1,2,3}',     'ACTIVE',    15, 'I lead a payment gateway team on Kotlin, Spring and Kafka.', NULL),
    ('f0000000-0000-4000-8000-000000000009', 91107, 91002, 91002, '{1,2,3,6}',   'REJECTED',  20, 'Backend engineer ready for a senior role.', 'Chưa có kinh nghiệm thiết kế hệ thống phân tán quy mô lớn.'),
    ('f0000000-0000-4000-8000-000000000010', 91108, 91023, 91023, '{1,2,3,4}',   'ACTIVE',    24, 'I build Airflow pipelines alongside my analyst work.', NULL),
    ('f0000000-0000-4000-8000-000000000012', 91109, 91023, 91023, '{1,2,3,4,6}', 'REJECTED',  30, 'Two years of Power BI dashboards for retail.', 'Ứng viên từ chối offer.'),
    ('f0000000-0000-4000-8000-000000000013', 91110, 91020, 91020, '{1,2,3,4,6}', 'REJECTED',  45, 'I ship React Native apps to both stores.', 'Offer expired'),
    ('f0000000-0000-4000-8000-000000000014', 91111, 91024, 92024, '{1,2,3}',     'ACTIVE',    10, 'Four years as a BA for mobile banking.', NULL),
    ('f0000000-0000-4000-8000-000000000015', 91124, 91015, 91015, '{1,2,3,4,5}', 'HIRED',     55, 'I have built risk data pipelines with Spark.', NULL),
    ('f0000000-0000-4000-8000-000000000016', 91124, 91014, 91014, '{1,6}',       'REJECTED',  50, 'Interested in moving into data science.', 'Kinh nghiệm chưa phù hợp với mảng dữ liệu rủi ro.'),
    -- Mekong Digital
    ('f0000000-0000-4000-8000-000000000017', 91116, 91020, 91020, '{1,2}',       'ACTIVE',    3,  'React Native developer, comfortable with React on the web.', NULL),
    ('f0000000-0000-4000-8000-000000000018', 91117, 91025, 91025, '{1,2,3}',     'ACTIVE',    6,  'Brand and UI design for e-commerce clients.', NULL),
    ('f0000000-0000-4000-8000-000000000019', 91119, 91023, 91023, '{1}',         'ACTIVE',    1,  'Learning NLP and transformers.', NULL)
) AS a(id, job, cand, cv, path, status, days, letter, reason);

-- Default stages for every job that has applicants (other jobs get them on their first application).
INSERT INTO ats_db.pipeline_stages (id, tenant_id, job_id, name, sequence_order, terminal, terminal_status, created_at)
SELECT pg_temp.stage_uuid(j.id, s.seq), j.tenant_id, pg_temp.job_uuid(j.id), pg_temp.stage_name(s.seq), s.seq,
       s.seq IN (5, 6), CASE s.seq WHEN 5 THEN 'HIRED' WHEN 6 THEN 'REJECTED' END, j.published_at
FROM job_db.jobs j CROSS JOIN generate_series(1, 6) AS s(seq)
WHERE j.id IN (SELECT DISTINCT job FROM seed_app);

INSERT INTO ats_db.applications
    (id, tenant_id, job_id, candidate_id, cv_id, cover_letter, status, current_stage_id, rejection_reason, applied_at, updated_at)
SELECT a.id, j.tenant_id, pg_temp.job_uuid(a.job), c.user_uuid, pg_temp.cv_uuid(a.cv), a.letter, a.status,
       pg_temp.stage_uuid(a.job, a.path[array_length(a.path, 1)]), a.reason,
       NOW() - (a.days || ' days')::interval,
       NOW() - (a.days || ' days')::interval
             + ((array_length(a.path, 1) - 1) * a.days / array_length(a.path, 1)::numeric || ' days')::interval
FROM seed_app a JOIN job_db.jobs j ON j.id = a.job JOIN candidate_db.candidates c ON c.id = a.cand;

-- Stage history: one row per step of the path, dated evenly from applied_at towards now.
CREATE TEMP TABLE seed_step ON COMMIT DROP AS
SELECT a.id AS app_id, a.job, a.cand, i AS step, array_length(a.path, 1) AS steps,
       CASE WHEN i > 1 THEN a.path[i - 1] END AS from_seq, a.path[i] AS to_seq, a.status, a.reason,
       NOW() - (a.days || ' days')::interval + ((i - 1) * a.days / array_length(a.path, 1)::numeric || ' days')::interval AS at
FROM seed_app a, generate_subscripts(a.path, 1) AS i;

INSERT INTO ats_db.application_stage_history (id, application_id, from_stage_id, to_stage_id, actor_id, actor_name, reason, created_at)
SELECT md5('history:' || s.app_id || ':' || s.step)::uuid, s.app_id,
       CASE WHEN s.from_seq IS NOT NULL THEN pg_temp.stage_uuid(s.job, s.from_seq) END,
       pg_temp.stage_uuid(s.job, s.to_seq),
       CASE WHEN s.step = 1 THEN c.user_uuid ELSE u.id END,
       CASE WHEN s.step = 1 THEN c.full_name ELSE u.full_name END,
       CASE WHEN s.step = 1 THEN 'Application submitted'
            WHEN s.to_seq = 2 THEN 'Hồ sơ đạt yêu cầu sơ loại'
            WHEN s.to_seq = 3 THEN 'Mời phỏng vấn'
            WHEN s.to_seq = 4 THEN 'Đề xuất nhận việc'
            WHEN s.to_seq = 5 THEN 'Ứng viên đã nhận offer'
            ELSE s.reason END,
       s.at
FROM seed_step s
JOIN candidate_db.candidates c ON c.id = s.cand
JOIN job_db.jobs j ON j.id = s.job
JOIN iam_db.users u ON u.id = j.recruiter_id;

-- Notifications: the job's recruiter hears about each application; the candidate hears about the
-- latest stage change. Older ones are already read.
INSERT INTO ats_db.notifications (id, tenant_id, recipient_user_id, action_type, entity_type, entity_id, title, message, read, created_at, read_at)
SELECT md5('notify-submitted:' || a.id)::uuid, j.tenant_id, j.recruiter_id, 'APPLICATION_SUBMITTED', 'APPLICATION', a.id,
       'Hồ sơ ứng tuyển mới', c.full_name || ' đã ứng tuyển vị trí ' || j.title || '.',
       a.days > 3, NOW() - (a.days || ' days')::interval,
       CASE WHEN a.days > 3 THEN NOW() - (a.days - 1 || ' days')::interval END
FROM seed_app a JOIN job_db.jobs j ON j.id = a.job JOIN candidate_db.candidates c ON c.id = a.cand
UNION ALL
SELECT md5('notify-stage:' || s.app_id)::uuid, j.tenant_id, c.user_uuid,
       CASE WHEN s.to_seq = 5 THEN 'APPLICATION_HIRED' ELSE 'APPLICATION_STAGE_CHANGED' END, 'APPLICATION', s.app_id,
       CASE s.to_seq WHEN 2 THEN 'Hồ sơ đang được xem xét' WHEN 3 THEN 'Mời phỏng vấn' WHEN 4 THEN 'Mời nhận việc'
                     WHEN 5 THEN 'Chúc mừng, bạn đã trúng tuyển' ELSE 'Cập nhật hồ sơ ứng tuyển' END,
       CASE s.to_seq WHEN 6 THEN 'Rất tiếc, hồ sơ của bạn cho vị trí ' || j.title || ' chưa phù hợp.'
                     ELSE 'Hồ sơ của bạn cho vị trí ' || j.title || ' đã chuyển sang giai đoạn ' || pg_temp.stage_name(s.to_seq) || '.' END,
       s.at < NOW() - INTERVAL '3 days', s.at,
       CASE WHEN s.at < NOW() - INTERVAL '3 days' THEN s.at + INTERVAL '1 day' END
FROM seed_step s JOIN job_db.jobs j ON j.id = s.job JOIN candidate_db.candidates c ON c.id = s.cand
WHERE s.step = s.steps AND s.steps > 1;

INSERT INTO ats_db.audit_logs (id, tenant_id, actor_id, action_type, entity_type, entity_id, before_state, after_state, ip_address, device_info, created_at)
SELECT md5('ats-audit:' || s.app_id || ':' || s.step)::uuid, j.tenant_id, j.recruiter_id,
       'APPLICATION_STAGE_CHANGED', 'APPLICATION', s.app_id,
       jsonb_build_object('stage', pg_temp.stage_name(s.from_seq)), jsonb_build_object('stage', pg_temp.stage_name(s.to_seq)),
       '127.0.0.1', 'Demo browser', s.at
FROM seed_step s JOIN job_db.jobs j ON j.id = s.job
WHERE s.step > 1
ON CONFLICT (id) DO NOTHING;

-- =====================================================================================
-- 6. Interviews (participants are recruiters/HR of the same tenant)
-- =====================================================================================
-- day = days from today (negative = past); NULL date for slot selection.
CREATE TEMP TABLE seed_iv ON COMMIT DROP AS
SELECT v.id::uuid AS id, v.app::uuid AS app, v.type, v.status, v.day, v.start::time AS start, v.minutes,
       v.place, v.notes, v.creator, v.participants::int[] AS participants
FROM (VALUES
    ('90000000-0000-4000-8000-000000000001', '50000000-0000-4000-8000-000000000002', 'TECHNICAL',  'COMPLETED', -4,   '09:00', 60,
     'https://meet.example.com/dtg-binh', 'Phỏng vấn kỹ thuật: Java, REST API, giải quyết vấn đề.', 2, '{2}'),
    ('90000000-0000-4000-8000-000000000002', '50000000-0000-4000-8000-000000000003', 'HR', 'AWAITING_CANDIDATE_SELECTION', NULL, NULL, 45,
     'https://meet.example.com/dtg-chi', 'Vui lòng chọn một khung giờ phù hợp.', 2, '{2}'),
    ('90000000-0000-4000-8000-000000000003', '50000000-0000-4000-8000-000000000006', 'FINAL',      'COMPLETED', -14,  '14:00', 60,
     '12 Nguyen Hue, Ho Chi Minh City', 'Phỏng vấn vòng cuối với HR và trưởng nhóm.', 1, '{1,2}'),
    ('90000000-0000-4000-8000-000000000004', 'f0000000-0000-4000-8000-000000000001', 'TECHNICAL',  'SCHEDULED', 3,    '14:00', 60,
     'https://meet.example.com/dtg-uyen', 'Live coding: viết test Selenium cho trang đăng nhập.', 2, '{2}'),
    ('90000000-0000-4000-8000-000000000005', 'f0000000-0000-4000-8000-000000000005', 'HR', 'CANCELLED', 1,    '10:00', 45,
     'https://meet.example.com/dtg-nam', 'Ứng viên báo bận, chờ sắp xếp lại lịch.', 2, '{2}'),
    ('90000000-0000-4000-8000-000000000006', 'f0000000-0000-4000-8000-000000000006', 'TECHNICAL',  'COMPLETED', -5,   '15:00', 90,
     'https://meet.example.com/dtg-tam', 'System design: thiết kế dịch vụ thanh toán.', 2, '{2}'),
    ('90000000-0000-4000-8000-000000000007', 'f0000000-0000-4000-8000-000000000008', 'HR',         'COMPLETED', -4,   '10:00', 30,
     'Phone call', 'Trao đổi kỳ vọng lương và thời gian onboard.', 101, '{101}'),
    ('90000000-0000-4000-8000-000000000008', 'f0000000-0000-4000-8000-000000000008', 'FINAL',      'SCHEDULED', 5,    '10:00', 90,
     'Saigon Fintech, 99 Le Loi, Ho Chi Minh City', 'Vòng cuối với CTO.', 101, '{101,103}'),
    ('90000000-0000-4000-8000-000000000009', 'f0000000-0000-4000-8000-000000000009', 'TECHNICAL',  'COMPLETED', -8,   '09:30', 60,
     'https://meet.example.com/sf-binh', 'Phỏng vấn kỹ thuật vị trí Senior.', 103, '{103}'),
    ('90000000-0000-4000-8000-000000000010', 'f0000000-0000-4000-8000-000000000010', 'TECHNICAL', 'COMPLETED', -9,   '16:00', 60,
     'https://meet.example.com/sf-vinh-de', 'Phỏng vấn kỹ thuật Data Engineer.', 103, '{103}'),
    ('90000000-0000-4000-8000-000000000011', 'f0000000-0000-4000-8000-000000000012', 'HR',      'COMPLETED', -14,  '11:00', 30,
     'Phone call', 'Phỏng vấn qua điện thoại vị trí Data Analyst.', 103, '{103}'),
    ('90000000-0000-4000-8000-000000000012', 'f0000000-0000-4000-8000-000000000013', 'TECHNICAL',  'COMPLETED', -25,  '14:00', 60,
     'https://meet.example.com/sf-son', 'Phỏng vấn kỹ thuật React Native.', 103, '{103}'),
    ('90000000-0000-4000-8000-000000000013', 'f0000000-0000-4000-8000-000000000014', 'BEHAVIORAL', 'COMPLETED', -2,   '09:00', 60,
     'Saigon Fintech, 99 Le Loi, Ho Chi Minh City', 'Phỏng vấn hành vi với HR và recruiter.', 101, '{101,103}'),
    ('90000000-0000-4000-8000-000000000014', 'f0000000-0000-4000-8000-000000000015', 'TECHNICAL',  'COMPLETED', -30,  '10:00', 60,
     'https://meet.example.com/sf-mai', 'Phỏng vấn kỹ thuật Risk Data Scientist.', 101, '{101}'),
    ('90000000-0000-4000-8000-000000000015', 'f0000000-0000-4000-8000-000000000018', 'BEHAVIORAL',  'AWAITING_CANDIDATE_SELECTION', NULL, NULL, 60,
     'Mekong Digital, 40 Pasteur, Ho Chi Minh City', 'Mang theo portfolio. Vui lòng chọn khung giờ.', 104, '{104}')
) AS v(id, app, type, status, day, start, minutes, place, notes, creator, participants);

INSERT INTO interview_db.interviews
    (id, application_id, tenant_id, candidate_id, scheduled_date, start_time, duration_minutes, interview_type,
     location_or_url, notes, status, created_by, created_at, updated_at, candidate_selected_slot_index)
SELECT v.id, v.app, a.tenant_id, a.candidate_id,
       CASE WHEN v.day IS NOT NULL THEN CURRENT_DATE + v.day END, v.start, v.minutes, v.type, v.place, v.notes,
       v.status, pg_temp.uid(v.creator),
       NOW() - (COALESCE(GREATEST(-v.day, 0), 0) + 2 || ' days')::interval, NOW() - INTERVAL '1 day', NULL
FROM seed_iv v JOIN ats_db.applications a ON a.id = v.app;

INSERT INTO interview_db.interview_participants (interview_id, user_id)
SELECT v.id, pg_temp.uid(p) FROM seed_iv v, unnest(v.participants) AS p;

INSERT INTO interview_db.interview_time_slots (interview_id, slot_order, slot_date, start_time, end_time) VALUES
    ('90000000-0000-4000-8000-000000000002', 0, CURRENT_DATE + 3, '10:00', '10:45'),
    ('90000000-0000-4000-8000-000000000002', 1, CURRENT_DATE + 4, '14:00', '14:45'),
    ('90000000-0000-4000-8000-000000000002', 2, CURRENT_DATE + 5, '09:00', '09:45'),
    ('90000000-0000-4000-8000-000000000015', 0, CURRENT_DATE + 2, '09:00', '10:00'),
    ('90000000-0000-4000-8000-000000000015', 1, CURRENT_DATE + 2, '15:00', '16:00'),
    ('90000000-0000-4000-8000-000000000015', 2, CURRENT_DATE + 6, '10:00', '11:00');

-- Every recommendation value is used. iv 13 still waits for hr.fintech's feedback (test the form).
INSERT INTO interview_db.interview_feedbacks (id, interview_id, tenant_id, reviewer_id, score, feedback, recommendation, created_at, updated_at)
SELECT md5('feedback:' || f.iv || ':' || f.reviewer)::uuid, f.iv::uuid, i.tenant_id, pg_temp.uid(f.reviewer), f.score,
       f.feedback, f.rec, (i.scheduled_date + i.start_time + INTERVAL '2 hours'), (i.scheduled_date + i.start_time + INTERVAL '2 hours')
FROM (VALUES
    ('90000000-0000-4000-8000-000000000001', 2,   4, 'Nền tảng Java/Spring vững, giao tiếp rõ ràng.', 'OFFER'),
    ('90000000-0000-4000-8000-000000000003', 1,   5, 'Phù hợp văn hoá, kỹ năng kiểm thử tốt.', 'OFFER'),
    ('90000000-0000-4000-8000-000000000003', 2,   4, 'Đồng ý tuyển.', 'OFFER'),
    ('90000000-0000-4000-8000-000000000006', 2,   5, 'Thiết kế hệ thống xuất sắc, có kinh nghiệm dẫn dắt.', 'OFFER'),
    ('90000000-0000-4000-8000-000000000007', 101, 4, 'Kỳ vọng lương trong ngân sách, có thể onboard sau 30 ngày.', 'PROCEED'),
    ('90000000-0000-4000-8000-000000000009', 103, 2, 'Chưa có kinh nghiệm thiết kế hệ thống phân tán quy mô lớn.', 'REJECT'),
    ('90000000-0000-4000-8000-000000000010', 103, 4, 'Nắm vững Airflow và SQL, cần thêm kinh nghiệm Spark.', 'OFFER'),
    ('90000000-0000-4000-8000-000000000011', 103, 4, 'Kỹ năng Power BI tốt.', 'PROCEED'),
    ('90000000-0000-4000-8000-000000000012', 103, 4, 'Đã phát hành nhiều app React Native.', 'OFFER'),
    ('90000000-0000-4000-8000-000000000013', 103, 3, 'Kinh nghiệm ngân hàng tốt nhưng cần thêm ý kiến về kỹ năng SQL.', 'SECOND_OPINION'),
    ('90000000-0000-4000-8000-000000000014', 101, 5, 'Mô hình rủi ro tín dụng rất tốt.', 'OFFER')
) AS f(iv, reviewer, score, feedback, rec)
JOIN interview_db.interviews i ON i.id = f.iv::uuid;

-- Candidate-facing interview notifications.
INSERT INTO ats_db.notifications (id, tenant_id, recipient_user_id, action_type, entity_type, entity_id, title, message, read, created_at)
SELECT md5('notify-interview:' || i.id)::uuid, i.tenant_id, i.candidate_id,
       CASE i.status WHEN 'AWAITING_CANDIDATE_SELECTION' THEN 'INTERVIEW_SLOTS_PROPOSED' WHEN 'CANCELLED' THEN 'INTERVIEW_CANCELLED'
                     ELSE 'INTERVIEW_SCHEDULED' END,
       'INTERVIEW', i.id,
       CASE i.status WHEN 'AWAITING_CANDIDATE_SELECTION' THEN 'Chọn lịch phỏng vấn' WHEN 'CANCELLED' THEN 'Lịch phỏng vấn đã bị huỷ'
                     ELSE 'Lịch phỏng vấn mới' END,
       CASE i.status WHEN 'AWAITING_CANDIDATE_SELECTION' THEN 'Nhà tuyển dụng đã đề xuất các khung giờ phỏng vấn, vui lòng chọn một khung giờ.'
                     WHEN 'CANCELLED' THEN 'Lịch phỏng vấn ngày ' || to_char(i.scheduled_date, 'DD/MM/YYYY') || ' đã bị huỷ.'
                     ELSE 'Bạn có lịch phỏng vấn ngày ' || to_char(i.scheduled_date, 'DD/MM/YYYY') || ' lúc ' || to_char(i.start_time, 'HH24:MI') || '.' END,
       i.status = 'COMPLETED', i.created_at
FROM interview_db.interviews i WHERE i.id IN (SELECT id FROM seed_iv);

-- =====================================================================================
-- 7. Offers (only for applications that reached Offered; one active offer per application)
-- =====================================================================================
CREATE TEMP TABLE seed_offer ON COMMIT DROP AS
SELECT o.id::uuid AS id, o.app::uuid AS app, o.salary, o.start_in, o.expiry_in, o.status, o.created, o.responded, o.notes, o.creator
FROM (VALUES
    ('a0000000-0000-4000-8000-000000000001', '50000000-0000-4000-8000-000000000002', 22000000, 30, 10,  'SENT',      2,  NULL,
     'Offer vị trí Junior Java Developer. Vui lòng phản hồi trước hạn.', 1),
    ('a0000000-0000-4000-8000-000000000002', 'f0000000-0000-4000-8000-000000000006', 38000000, 30, 14,  'DRAFT',     2,  NULL,
     'Bản nháp: chờ duyệt mức lương trước khi gửi.', 1),
    ('a0000000-0000-4000-8000-000000000003', '50000000-0000-4000-8000-000000000006', 26000000, 7,  -5,  'ACCEPTED',  11, 7,
     'Offer vị trí Junior Java Developer.', 1),
    ('a0000000-0000-4000-8000-000000000004', 'f0000000-0000-4000-8000-000000000015', 42000000, -5, -14, 'ACCEPTED',  21, 15,
     'Offer Risk Data Scientist.', 101),
    ('a0000000-0000-4000-8000-000000000005', 'f0000000-0000-4000-8000-000000000012', 20000000, 20, -4,  'DECLINED',  11, 7,
     'Offer Data Analyst.', 101),
    ('a0000000-0000-4000-8000-000000000006', 'f0000000-0000-4000-8000-000000000013', 35000000, 14, -10, 'EXPIRED',   17, NULL,
     'Offer Mobile Developer (React Native).', 101),
    ('a0000000-0000-4000-8000-000000000007', 'f0000000-0000-4000-8000-000000000010', 40000000, 30, 9,   'WITHDRAWN', 5,  NULL,
     'Công ty tạm dừng vị trí để điều chỉnh ngân sách; sẽ gửi offer mới.', 101)
) AS o(id, app, salary, start_in, expiry_in, status, created, responded, notes, creator);

INSERT INTO offer_db.offers
    (id, application_id, tenant_id, candidate_id, proposed_salary, currency, start_date, expiry_date, notes, status,
     created_by, responded_at, created_at, updated_at)
SELECT o.id, o.app, a.tenant_id, a.candidate_id, o.salary, 'VND', CURRENT_DATE + o.start_in, CURRENT_DATE + o.expiry_in,
       o.notes, o.status, pg_temp.uid(o.creator),
       CASE WHEN o.responded IS NOT NULL THEN NOW() - (o.responded || ' days')::interval END,
       NOW() - (o.created || ' days')::interval,
       NOW() - (COALESCE(o.responded, LEAST(o.created, 2)) || ' days')::interval
FROM seed_offer o JOIN ats_db.applications a ON a.id = o.app;

-- Audit trail per offer: CREATE_DRAFT, then SEND_OFFER, then the final action.
INSERT INTO offer_db.audit_logs (id, offer_id, tenant_id, actor_id, action, old_status, new_status, notes, created_at)
SELECT md5('offer-audit:' || x.id || ':' || x.n)::uuid, x.id, x.tenant_id, x.actor, x.action, x.old_status, x.new_status, x.notes, x.at
FROM (
    SELECT o.id, a.tenant_id, 1 AS n, pg_temp.uid(o.creator) AS actor, 'CREATE_DRAFT' AS action, NULL AS old_status,
           'DRAFT' AS new_status, 'Tạo bản nháp offer' AS notes, NOW() - (o.created || ' days')::interval AS at
    FROM seed_offer o JOIN ats_db.applications a ON a.id = o.app
    UNION ALL
    SELECT o.id, a.tenant_id, 2, pg_temp.uid(o.creator), 'SEND_OFFER', 'DRAFT', 'SENT', 'Gửi offer cho ứng viên',
           NOW() - (o.created || ' days')::interval + INTERVAL '2 hours'
    FROM seed_offer o JOIN ats_db.applications a ON a.id = o.app WHERE o.status <> 'DRAFT'
    UNION ALL
    SELECT o.id, a.tenant_id, 3,
           CASE WHEN o.status IN ('ACCEPTED', 'DECLINED') THEN a.candidate_id
                WHEN o.status = 'WITHDRAWN' THEN pg_temp.uid(o.creator) END,
           CASE o.status WHEN 'ACCEPTED' THEN 'ACCEPT_OFFER' WHEN 'DECLINED' THEN 'DECLINE_OFFER'
                         WHEN 'EXPIRED' THEN 'EXPIRE_OFFER' ELSE 'WITHDRAW_OFFER' END,
           'SENT', o.status,
           CASE o.status WHEN 'ACCEPTED' THEN 'Offer accepted by candidate' WHEN 'DECLINED' THEN 'Offer declined by candidate'
                         WHEN 'EXPIRED' THEN 'Offer expired' ELSE 'Offer withdrawn by employer' END,
           CASE WHEN o.responded IS NOT NULL THEN NOW() - (o.responded || ' days')::interval
                WHEN o.status = 'EXPIRED' THEN (CURRENT_DATE + o.expiry_in + 1)::timestamptz
                ELSE NOW() - INTERVAL '2 days' END
    FROM seed_offer o JOIN ats_db.applications a ON a.id = o.app WHERE o.status IN ('ACCEPTED', 'DECLINED', 'EXPIRED', 'WITHDRAWN')
) AS x;

-- =====================================================================================
-- 8. Sequences: new rows created through the app get ids after the seeded ones
-- =====================================================================================
SELECT setval(pg_get_serial_sequence('iam_db.tenant_profiles', 'id'), GREATEST((SELECT MAX(id) FROM iam_db.tenant_profiles), 1));
SELECT setval(pg_get_serial_sequence('candidate_db.candidates', 'id'), GREATEST((SELECT MAX(id) FROM candidate_db.candidates), 1));
SELECT setval(pg_get_serial_sequence('candidate_db.candidate_cvs', 'id'), GREATEST((SELECT MAX(id) FROM candidate_db.candidate_cvs), 1));
SELECT setval(pg_get_serial_sequence('job_db.jobs', 'id'), GREATEST((SELECT MAX(id) FROM job_db.jobs), 1));

COMMIT;
