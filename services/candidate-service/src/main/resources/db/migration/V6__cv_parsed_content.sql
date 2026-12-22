-- The AI matching model scores the CV a candidate submitted, not their profile. Each CV is parsed once by
-- the AI service (POST /internal/cv/parse) into the sectioned text the model reads; the result is stored
-- here and redone when the parser version changes (or for CVs uploaded before this migration).
ALTER TABLE candidate_cvs
    ADD COLUMN parse_status       VARCHAR(20),   -- OK | UNREADABLE; NULL = not parsed yet
    ADD COLUMN parse_reason       VARCHAR(50),   -- why UNREADABLE, e.g. too_little_text
    ADD COLUMN parser_version     INT,
    ADD COLUMN parsed_sections    JSONB,         -- [{key, label, text}] in the order the model reads them
    ADD COLUMN parsed_skills      JSONB,         -- items of the CV's skills section
    ADD COLUMN experience_periods JSONB,         -- [{start: "YYYY-MM", end: "YYYY-MM" | null}]
    ADD COLUMN parsed_at          TIMESTAMP;
