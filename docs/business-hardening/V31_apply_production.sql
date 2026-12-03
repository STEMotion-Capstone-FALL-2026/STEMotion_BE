-- STEMotion production (Supabase): apply V31 publication withdrawal BY HAND, after V30 and before
-- deploying the backend that contains it (production runs ddl-auto=validate with Flyway disabled: a
-- backend that maps publications.withdrawn_at will not start without this).
--
-- Same statements as src/main/resources/db/migration/V31__publication_withdrawal.sql, wrapped in one
-- transaction with checks before and after. Run it in the Supabase SQL editor (or psql) as the schema
-- owner. Safe to run twice: the CHECKs are dropped by column and recreated, the columns use IF NOT EXISTS.
--
-- NOT APPLIED BY CLAUDE. Read, then run yourself.

BEGIN;

-- 0. Before: the single-column CHECKs V31 replaces (names may differ from the ones V31 recreates).
SELECT c.conrelid::regclass AS table_name, a.attname AS column_name, c.conname, pg_get_constraintdef(c.oid)
FROM pg_constraint c
JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
WHERE c.contype = 'c' AND array_length(c.conkey, 1) = 1
  AND (c.conrelid, a.attname) IN (('clip_projects'::regclass, 'video_status'), ('status_histories'::regclass, 'from_status'),
                                  ('status_histories'::regclass, 'to_status'), ('contribution_events'::regclass, 'event_type'));

-- 1. V31 itself.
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

-- 2. After: four CHECKs that list WITHDRAWN / PUBLICATION_WITHDRAWN, three new publications columns.
SELECT c.conrelid::regclass AS table_name, c.conname, pg_get_constraintdef(c.oid)
FROM pg_constraint c
WHERE c.conname IN ('clip_projects_video_status_check', 'status_histories_from_check',
                    'status_histories_to_check', 'ck_contribution_type');
SELECT column_name, data_type FROM information_schema.columns
WHERE table_name = 'publications' AND column_name IN ('withdrawn_at', 'withdrawn_by', 'withdraw_reason');

COMMIT;

-- Rollback (only while no row holds WITHDRAWN or PUBLICATION_WITHDRAWN; undeploy the V31 backend first):
-- BEGIN;
-- ALTER TABLE publications DROP COLUMN IF EXISTS withdraw_reason, DROP COLUMN IF EXISTS withdrawn_by,
--     DROP COLUMN IF EXISTS withdrawn_at;
-- ALTER TABLE clip_projects DROP CONSTRAINT clip_projects_video_status_check;
-- ALTER TABLE clip_projects ADD CONSTRAINT clip_projects_video_status_check
--     CHECK (video_status IN ('NOT_RENDERED', 'RENDERING', 'IN_QA', 'APPROVED', 'PUBLISHED'));
-- ALTER TABLE status_histories DROP CONSTRAINT status_histories_from_check;
-- ALTER TABLE status_histories ADD CONSTRAINT status_histories_from_check CHECK (from_status IN (
--     'DRAFT', 'SCRIPT_REVIEW', 'APPROVED', 'IN_PRODUCTION', 'CLIP_REVIEW', 'PUBLISHED', 'ARCHIVED'));
-- ALTER TABLE status_histories DROP CONSTRAINT status_histories_to_check;
-- ALTER TABLE status_histories ADD CONSTRAINT status_histories_to_check CHECK (to_status IN (
--     'DRAFT', 'SCRIPT_REVIEW', 'APPROVED', 'IN_PRODUCTION', 'CLIP_REVIEW', 'PUBLISHED', 'ARCHIVED'));
-- ALTER TABLE contribution_events DROP CONSTRAINT ck_contribution_type;
-- ALTER TABLE contribution_events ADD CONSTRAINT ck_contribution_type CHECK (event_type IN
--     ('SCRIPT_SUBMITTED', 'COMPOSITION_REVISED', 'REVIEW_DECIDED', 'NOTE_RESOLVED', 'PUBLISHED'));
-- COMMIT;
