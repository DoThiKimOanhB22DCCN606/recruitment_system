ALTER TABLE interviews
    ADD COLUMN location VARCHAR(500),
    ADD COLUMN meeting_url VARCHAR(500);

UPDATE interviews
SET meeting_url = CASE WHEN location_or_url ~* '^https?://' THEN location_or_url END,
    location = CASE WHEN location_or_url !~* '^https?://' THEN location_or_url END;
