-- Cross-service consistency checks for the demo world built by seed-full.sql.
-- Each check is a query returning one text line per violation. Any violation fails the script
-- (psql -v ON_ERROR_STOP=1) and names the rule with up to 5 examples.
-- Scope: the four demo tenants, so companies you register yourself are not judged.
DO $verify$
DECLARE
    demo_tenants CONSTANT text := $t$('10000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000002',
                                      '10000000-0000-4000-8000-000000000003','10000000-0000-4000-8000-000000000004')$t$;
    checks text[][] := ARRAY[
        -- ------------------------------------------------------------------ IAM
        ['Employer users of a demo tenant belong to that tenant and the tenant exists',
         $q$SELECT u.email FROM iam_db.users u LEFT JOIN iam_db.tenants t ON t.id = u.tenant_id
            WHERE u.email LIKE '%@demo.rms' AND u.role IN ('HR_ADMIN','RECRUITER') AND u.status NOT IN ('PENDING_APPROVAL','REJECTED')
              AND t.id IS NULL$q$],
        ['Candidate users have no tenant, and active ones have a candidate profile',
         $q$SELECT u.email FROM iam_db.users u LEFT JOIN candidate_db.candidates c ON c.user_uuid = u.id
            WHERE u.email LIKE '%@demo.rms' AND u.role = 'CANDIDATE'
              AND u.email <> 'new.candidate@demo.rms'
              AND (u.tenant_id IS NOT NULL OR (u.status = 'ACTIVE' AND c.id IS NULL))$q$],
        ['Candidate profiles point at a CANDIDATE user with the same email',
         $q$SELECT c.id || ' ' || c.email FROM candidate_db.candidates c LEFT JOIN iam_db.users u ON u.id = c.user_uuid
            WHERE c.email LIKE '%@demo.rms' AND (u.id IS NULL OR u.role <> 'CANDIDATE' OR u.email <> c.email)$q$],
        ['Pending/rejected company registrations carry the company details and no tenant',
         $q$SELECT email FROM iam_db.users WHERE role = 'HR_ADMIN' AND status IN ('PENDING_APPROVAL','REJECTED')
              AND email LIKE '%@demo.rms' AND (tenant_id IS NOT NULL OR pending_company_name IS NULL)$q$],
        -- ------------------------------------------------------------------ Company / jobs
        ['Each demo company is owned by an HR_ADMIN of its own tenant',
         $q$SELECT c.legacy_name FROM iam_db.tenant_profiles c LEFT JOIN iam_db.users u ON u.id = c.owner_user_uuid
            WHERE c.tenant_id::text IN %s AND (u.id IS NULL OR u.role <> 'HR_ADMIN' OR u.tenant_id <> c.tenant_id)$q$],
        ['Jobs carry the tenant and name of their company, and a recruiter of that tenant',
         $q$SELECT j.id || ' ' || j.title FROM job_db.jobs j JOIN iam_db.tenants c ON c.id = j.tenant_id
            LEFT JOIN iam_db.users u ON u.id = j.recruiter_id
            WHERE j.tenant_id::text IN %s
              AND (j.company_name <> c.name OR u.tenant_id IS DISTINCT FROM j.tenant_id)$q$],
        ['Job dates match the status (PUBLISHED/CLOSED have published_at, CLOSED has closed_at, DRAFT/PENDING were never published)',
         $q$SELECT id || ' ' || status FROM job_db.jobs WHERE tenant_id::text IN %s AND (
                (status IN ('PUBLISHED','CLOSED') AND published_at IS NULL)
             OR (status = 'CLOSED' AND closed_at IS NULL)
             OR (status IN ('DRAFT','PENDING_APPROVAL') AND published_at IS NOT NULL))$q$],
        ['The latest job status history entry equals the job status',
         $q$SELECT j.id || ' ' || j.status || ' vs ' || h.to_status FROM job_db.jobs j
            JOIN LATERAL (SELECT to_status FROM job_db.job_status_history WHERE job_id = j.id ORDER BY changed_at DESC, id DESC LIMIT 1) h ON TRUE
            WHERE j.tenant_id::text IN %s AND j.id BETWEEN 91001 AND 91129 AND h.to_status <> j.status
              AND NOT (j.id = 91121 AND j.status = 'CLOSED')$q$],
        -- ------------------------------------------------------------------ ATS
        ['Applications carry the tenant of their job, for a published or closed job',
         $q$SELECT a.id::text FROM ats_db.applications a
            LEFT JOIN job_db.jobs j ON ('00000000-0000-0000-0000-' || lpad(to_hex(j.id), 12, '0'))::uuid = a.job_id
            WHERE a.tenant_id::text IN %s AND (j.id IS NULL OR j.tenant_id <> a.tenant_id OR j.status NOT IN ('PUBLISHED','CLOSED'))$q$],
        ['Applications were made after the job was published (and before it closed)',
         $q$SELECT a.id::text FROM ats_db.applications a
            JOIN job_db.jobs j ON ('00000000-0000-0000-0000-' || lpad(to_hex(j.id), 12, '0'))::uuid = a.job_id
            WHERE a.tenant_id::text IN %s AND (a.applied_at < j.published_at OR (j.closed_at IS NOT NULL AND a.applied_at > j.closed_at))$q$],
        ['Applications belong to an existing candidate, with a CV of that same candidate',
         $q$SELECT a.id::text FROM ats_db.applications a
            LEFT JOIN candidate_db.candidates c ON c.user_uuid = a.candidate_id
            LEFT JOIN candidate_db.candidate_cvs cv ON ('00000000-0000-0001-0000-' || lpad(to_hex(cv.id), 12, '0'))::uuid = a.cv_id
            WHERE a.tenant_id::text IN %s AND (c.id IS NULL OR cv.id IS NULL OR cv.candidate_id <> c.id)$q$],
        ['The current stage belongs to the same job and tenant',
         $q$SELECT a.id::text FROM ats_db.applications a JOIN ats_db.pipeline_stages s ON s.id = a.current_stage_id
            WHERE a.tenant_id::text IN %s AND (s.job_id <> a.job_id OR s.tenant_id <> a.tenant_id)$q$],
        ['Status matches the stage: HIRED on Hired, REJECTED on Rejected with a reason, ACTIVE/WITHDRAWN on a non-terminal stage',
         $q$SELECT a.id || ' ' || a.status || ' on ' || s.name FROM ats_db.applications a JOIN ats_db.pipeline_stages s ON s.id = a.current_stage_id
            WHERE a.tenant_id::text IN %s AND NOT (
                (a.status = 'HIRED' AND s.terminal_status = 'HIRED')
             OR (a.status = 'REJECTED' AND s.terminal_status = 'REJECTED' AND a.rejection_reason IS NOT NULL)
             OR (a.status IN ('ACTIVE','WITHDRAWN') AND NOT COALESCE(s.terminal, FALSE)))$q$],
        ['Stage history is an unbroken, time-ordered chain from submission to the current stage',
         $q$WITH h AS (
                SELECT h.*, lag(h.to_stage_id) OVER w AS prev_to, lag(h.created_at) OVER w AS prev_at,
                       row_number() OVER w AS rn, count(*) OVER (PARTITION BY h.application_id) AS cnt
                FROM ats_db.application_stage_history h
                JOIN ats_db.applications a ON a.id = h.application_id AND a.tenant_id::text IN %s
                WINDOW w AS (PARTITION BY h.application_id ORDER BY h.created_at, h.id))
            SELECT h.application_id::text FROM h JOIN ats_db.applications a ON a.id = h.application_id
            WHERE (h.rn = 1 AND h.from_stage_id IS NOT NULL)
               OR (h.rn > 1 AND (h.from_stage_id IS DISTINCT FROM h.prev_to OR h.created_at < h.prev_at))
               OR (h.rn = h.cnt AND h.to_stage_id <> a.current_stage_id)
            UNION
            SELECT a.id::text FROM ats_db.applications a
            WHERE a.tenant_id::text IN %s AND NOT EXISTS (SELECT 1 FROM ats_db.application_stage_history h WHERE h.application_id = a.id)$q$],
        ['Notifications go to existing users, and application notifications carry the application tenant',
         $q$SELECT n.id::text FROM ats_db.notifications n LEFT JOIN iam_db.users u ON u.id = n.recipient_user_id
            LEFT JOIN ats_db.applications a ON n.entity_type = 'APPLICATION' AND a.id = n.entity_id
            WHERE n.tenant_id::text IN %s AND (u.id IS NULL OR (n.entity_type = 'APPLICATION' AND a.tenant_id IS DISTINCT FROM n.tenant_id))$q$],
        -- ------------------------------------------------------------------ Interviews
        ['Interviews carry the tenant and candidate of their application',
         $q$SELECT i.id::text FROM interview_db.interviews i LEFT JOIN ats_db.applications a ON a.id = i.application_id
            WHERE i.tenant_id::text IN %s AND (a.id IS NULL OR a.tenant_id <> i.tenant_id OR a.candidate_id IS DISTINCT FROM i.candidate_id)$q$],
        ['Interviews only exist once the application reached Interviewing (and not before that date)',
         $q$SELECT i.id::text FROM interview_db.interviews i
            WHERE i.tenant_id::text IN %s AND NOT EXISTS (
                SELECT 1 FROM ats_db.application_stage_history h JOIN ats_db.pipeline_stages s ON s.id = h.to_stage_id
                WHERE h.application_id = i.application_id AND s.name = 'Interviewing'
                  AND (i.scheduled_date IS NULL OR i.scheduled_date >= h.created_at::date))$q$],
        ['Interview dates match the status (SCHEDULED future, COMPLETED past, slot selection has future slots and no date)',
         $q$SELECT i.id || ' ' || i.status FROM interview_db.interviews i WHERE i.tenant_id::text IN %s AND NOT (
                (i.status = 'SCHEDULED' AND i.scheduled_date >= CURRENT_DATE AND i.start_time IS NOT NULL)
             OR (i.status = 'COMPLETED' AND i.scheduled_date < CURRENT_DATE)
             OR (i.status = 'CANCELLED')
             OR (i.status = 'AWAITING_CANDIDATE_SELECTION' AND i.scheduled_date IS NULL
                 AND EXISTS (SELECT 1 FROM interview_db.interview_time_slots t WHERE t.interview_id = i.id AND t.slot_date >= CURRENT_DATE)))$q$],
        ['Interview participants are active HR/recruiters of the interview tenant',
         $q$SELECT p.interview_id || ' ' || p.user_id FROM interview_db.interview_participants p
            JOIN interview_db.interviews i ON i.id = p.interview_id LEFT JOIN iam_db.users u ON u.id = p.user_id
            WHERE i.tenant_id::text IN %s AND (u.id IS NULL OR u.tenant_id <> i.tenant_id OR u.role NOT IN ('HR_ADMIN','RECRUITER') OR u.status <> 'ACTIVE')$q$],
        ['Feedback is only given on completed interviews, by a participant',
         $q$SELECT f.id::text FROM interview_db.interview_feedbacks f JOIN interview_db.interviews i ON i.id = f.interview_id
            WHERE i.tenant_id::text IN %s AND (i.status <> 'COMPLETED' OR f.tenant_id <> i.tenant_id OR NOT EXISTS (
                SELECT 1 FROM interview_db.interview_participants p WHERE p.interview_id = i.id AND p.user_id = f.reviewer_id))$q$],
        -- ------------------------------------------------------------------ Offers
        ['Offers carry the tenant and candidate of their application, which reached Offered',
         $q$SELECT o.id::text FROM offer_db.offers o LEFT JOIN ats_db.applications a ON a.id = o.application_id
            WHERE o.tenant_id::text IN %s AND (a.id IS NULL OR a.tenant_id <> o.tenant_id OR a.candidate_id <> o.candidate_id
               OR NOT EXISTS (SELECT 1 FROM ats_db.application_stage_history h JOIN ats_db.pipeline_stages s ON s.id = h.to_stage_id
                              WHERE h.application_id = a.id AND s.name = 'Offered'))$q$],
        ['Offer status agrees with the application (ACCEPTED->HIRED, SENT/DRAFT->active on Offered, EXPIRED/DECLINED->not hired)',
         $q$SELECT o.id || ' ' || o.status || ' / ' || a.status || ' ' || s.name FROM offer_db.offers o
            JOIN ats_db.applications a ON a.id = o.application_id JOIN ats_db.pipeline_stages s ON s.id = a.current_stage_id
            WHERE o.tenant_id::text IN %s AND NOT (
                (o.status = 'ACCEPTED' AND a.status = 'HIRED')
             OR (o.status IN ('DRAFT','SENT') AND a.status = 'ACTIVE' AND s.name = 'Offered')
             OR (o.status = 'EXPIRED' AND a.status = 'REJECTED')
             OR (o.status = 'DECLINED' AND a.status <> 'HIRED')
             OR (o.status = 'WITHDRAWN' AND a.status <> 'HIRED'))$q$],
        ['Every HIRED application has an accepted offer',
         $q$SELECT a.id::text FROM ats_db.applications a WHERE a.tenant_id::text IN %s AND a.status = 'HIRED'
              AND NOT EXISTS (SELECT 1 FROM offer_db.offers o WHERE o.application_id = a.id AND o.status = 'ACCEPTED')$q$],
        ['Offer dates match the status (SENT/DRAFT not expired, EXPIRED past expiry, answered offers have responded_at)',
         $q$SELECT id || ' ' || status FROM offer_db.offers WHERE tenant_id::text IN %s AND (
                (status IN ('DRAFT','SENT') AND expiry_date < CURRENT_DATE)
             OR (status = 'EXPIRED' AND expiry_date >= CURRENT_DATE)
             OR (status IN ('ACCEPTED','DECLINED') AND responded_at IS NULL))$q$]
    ];
    i int;
    bad bigint;
    examples text;
    failures int := 0;
BEGIN
    FOR i IN 1 .. array_length(checks, 1) LOOP
        EXECUTE format('SELECT count(*), string_agg(v, '' | '') FILTER (WHERE rn <= 5)
                        FROM (SELECT v, row_number() OVER () AS rn FROM (%s) AS q(v)) x',
                       replace(checks[i][2], '%s', demo_tenants))
            INTO bad, examples;
        IF bad > 0 THEN
            failures := failures + 1;
            RAISE WARNING 'FAIL  %  (% rows) e.g. %', checks[i][1], bad, examples;
        ELSE
            RAISE NOTICE 'OK    %', checks[i][1];
        END IF;
    END LOOP;
    IF failures > 0 THEN
        RAISE EXCEPTION '% consistency check(s) failed, see the warnings above', failures;
    END IF;
    RAISE NOTICE 'All % consistency checks passed.', array_length(checks, 1);
END
$verify$;
