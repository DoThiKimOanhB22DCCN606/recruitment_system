UPDATE iam_db.users
SET status = CASE
    WHEN role = 'HR_ADMIN' THEN 'PENDING_APPROVAL'
    ELSE 'ACTIVE'
END
WHERE status = 'PENDING_VERIFICATION';

ALTER TABLE iam_db.users ALTER COLUMN status SET DEFAULT 'ACTIVE';
ALTER TABLE iam_db.users DROP CONSTRAINT chk_user_status;
ALTER TABLE iam_db.users ADD CONSTRAINT chk_user_status
    CHECK (status IN ('PENDING_APPROVAL','REJECTED','ACTIVE','LOCKED','DEACTIVATED'));

DROP TABLE IF EXISTS iam_db.email_verification_tokens;
