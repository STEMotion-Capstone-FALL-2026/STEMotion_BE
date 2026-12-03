-- V31: a published clip can be withdrawn (BR-NEW-E, temporary label).
--
-- 1. clip_projects.video_status and status_histories.from_status / to_status accept WITHDRAWN,
--    a final state reached only from PUBLISHED. The withdrawal is a PIPELINE_TRANSITION
--    PUBLISHED -> WITHDRAWN whose reason sits in status_histories.reason, so
--    status_history_event_shape needs no change.
-- 2. contribution_events.event_type accepts PUBLICATION_WITHDRAWN.
-- 3. publications keeps its rows (and UNIQUE(project_id, platform)); each row gains who withdrew
--    it, when and why. withdrawn_by holds a user id without a foreign key, like V27/V28/V30.
--
-- The single-column CHECKs are found by their column in pg_constraint, never by a guessed name,
-- because the production schema was not necessarily created by these migrations; each is then
-- recreated under the name V1/V28 gave it.
--
-- Rollback (by hand, only while no row holds WITHDRAWN or PUBLICATION_WITHDRAWN):
--   ALTER TABLE publications DROP COLUMN IF EXISTS withdraw_reason, DROP COLUMN IF EXISTS withdrawn_by,
--       DROP COLUMN IF EXISTS withdrawn_at;
--   then recreate the four CHECKs below without WITHDRAWN / PUBLICATION_WITHDRAWN
--   (the value lists of V1__initial_schema.sql and V28__collaboration_and_ai_settings.sql).

DO $$
DECLARE
    target record;
    ck record;
BEGIN
    FOR target IN
        SELECT * FROM (VALUES
            ('clip_projects', 'video_status'),
            ('status_histories', 'from_status'),
            ('status_histories', 'to_status'),
            ('contribution_events', 'event_type')
        ) AS t (table_name, column_name)
    LOOP
        FOR ck IN
            SELECT c.conname
            FROM pg_constraint c
            JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
            WHERE c.contype = 'c'
              AND c.conrelid = target.table_name::regclass
              AND array_length(c.conkey, 1) = 1
              AND a.attname = target.column_name
        LOOP
            RAISE NOTICE 'V31: %.% drops CHECK %', target.table_name, target.column_name, ck.conname;
            EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I', target.table_name, ck.conname);
        END LOOP;
    END LOOP;
END $$;

ALTER TABLE clip_projects ADD CONSTRAINT clip_projects_video_status_check
    CHECK (video_status IN ('NOT_RENDERED', 'RENDERING', 'IN_QA', 'APPROVED', 'PUBLISHED', 'WITHDRAWN'));

ALTER TABLE status_histories ADD CONSTRAINT status_histories_from_check CHECK (from_status IN (
    'DRAFT', 'SCRIPT_REVIEW', 'APPROVED', 'IN_PRODUCTION', 'CLIP_REVIEW', 'PUBLISHED', 'ARCHIVED', 'WITHDRAWN'));
ALTER TABLE status_histories ADD CONSTRAINT status_histories_to_check CHECK (to_status IN (
    'DRAFT', 'SCRIPT_REVIEW', 'APPROVED', 'IN_PRODUCTION', 'CLIP_REVIEW', 'PUBLISHED', 'ARCHIVED', 'WITHDRAWN'));

ALTER TABLE contribution_events ADD CONSTRAINT ck_contribution_type CHECK (event_type IN
    ('SCRIPT_SUBMITTED', 'COMPOSITION_REVISED', 'REVIEW_DECIDED', 'NOTE_RESOLVED', 'PUBLISHED',
     'PUBLICATION_WITHDRAWN'));

ALTER TABLE publications ADD COLUMN IF NOT EXISTS withdrawn_at TIMESTAMP(6);
ALTER TABLE publications ADD COLUMN IF NOT EXISTS withdrawn_by VARCHAR(36);
ALTER TABLE publications ADD COLUMN IF NOT EXISTS withdraw_reason TEXT;
