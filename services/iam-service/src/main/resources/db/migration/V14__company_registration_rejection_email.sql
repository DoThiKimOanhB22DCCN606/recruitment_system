ALTER TABLE iam_db.company_approval_emails
    DROP CONSTRAINT company_approval_emails_user_id_key,
    ADD COLUMN rejected BOOLEAN NOT NULL DEFAULT FALSE;
