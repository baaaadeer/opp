ALTER TABLE fixes ALTER COLUMN version_number DROP NOT NULL;

ALTER TABLE fixes ADD COLUMN legacy_submission boolean NOT NULL DEFAULT false;
ALTER TABLE fixes DROP CONSTRAINT fixes_review_check;
ALTER TABLE fixes ADD CONSTRAINT fixes_review_check CHECK (
    (review_result IS NULL) = (reviewed_at IS NULL)
    AND (review_result IS NULL) = (reviewer_id IS NULL)
    AND (review_result IS NULL OR submitted_at IS NOT NULL OR legacy_submission)
);

ALTER TABLE attachments ADD COLUMN fix_number integer;
ALTER TABLE attachments ADD COLUMN added_by uuid REFERENCES users(id);
ALTER TABLE attachments ADD CONSTRAINT attachments_fix_fk
    FOREIGN KEY (project_id, ticket_number, fix_number)
    REFERENCES fixes (project_id, ticket_number, number) ON DELETE CASCADE;
