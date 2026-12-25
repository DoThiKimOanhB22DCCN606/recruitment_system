ALTER TABLE interviews ADD COLUMN candidate_message VARCHAR(1000);
ALTER TABLE interviews DROP CONSTRAINT ck_interview_status;
ALTER TABLE interviews ADD CONSTRAINT ck_interview_status CHECK (
    status IN ('AWAITING_CANDIDATE_SELECTION', 'SCHEDULED', 'RESCHEDULE_REQUESTED',
               'DECLINED', 'CANCELLED', 'COMPLETED')
);
