ALTER TABLE interviews
    ADD COLUMN legacy_interview_format VARCHAR(30),
    ALTER COLUMN interview_type DROP NOT NULL;

-- The previous formats do not identify a round. Keep them separately for historical records.
UPDATE interviews
SET legacy_interview_format = interview_type,
    interview_type = NULL
WHERE interview_type IN ('IN_PERSON', 'PHONE', 'VIDEO_CALL');

ALTER TABLE interviews
    DROP CONSTRAINT ck_interview_type,
    ADD CONSTRAINT ck_interview_type CHECK (
        (interview_type IS NOT NULL AND interview_type IN ('HR', 'TECHNICAL', 'BEHAVIORAL', 'FINAL'))
        OR (interview_type IS NULL AND legacy_interview_format IS NOT NULL)
    ),
    ADD CONSTRAINT ck_legacy_interview_format CHECK (
        legacy_interview_format IN ('IN_PERSON', 'PHONE', 'VIDEO_CALL')
    );
