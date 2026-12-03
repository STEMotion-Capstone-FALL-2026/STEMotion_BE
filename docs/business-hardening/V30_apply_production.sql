-- STEMotion production (Supabase): apply V30 workspace lifecycle BY HAND, before deploying the
-- backend that contains it (production runs ddl-auto=validate with Flyway disabled: a backend that
-- expects workspaces.status will not start without this).
--
-- Same statements as src/main/resources/db/migration/V30__workspace_lifecycle.sql, wrapped in one
-- transaction with checks before and after. Run it in the Supabase SQL editor (or psql) as the
-- schema owner. It is safe to run twice: the column and CHECK use IF [NOT] EXISTS, and the foreign
-- key is recreated in place.
--
-- NOT APPLIED BY CLAUDE. Read, then run yourself.

BEGIN;

-- 0. Before: what the clip_projects -> workspaces foreign key does today (expect confdeltype 'c' = CASCADE).
SELECT c.conname, a.attname, c.confdeltype
FROM pg_constraint c
JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
WHERE c.contype = 'f' AND c.conrelid = 'clip_projects'::regclass AND c.confrelid = 'workspaces'::regclass;

-- 1. Lifecycle columns; every existing workspace becomes ACTIVE.
ALTER TABLE workspaces ADD COLUMN IF NOT EXISTS status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE workspaces DROP CONSTRAINT IF EXISTS workspaces_status_check;
ALTER TABLE workspaces ADD CONSTRAINT workspaces_status_check CHECK (status IN ('ACTIVE', 'INACTIVE', 'ARCHIVED'));
ALTER TABLE workspaces ADD COLUMN IF NOT EXISTS status_reason TEXT;
ALTER TABLE workspaces ADD COLUMN IF NOT EXISTS status_changed_by VARCHAR(36);
ALTER TABLE workspaces ADD COLUMN IF NOT EXISTS status_changed_at TIMESTAMP(6);

-- 2. clip_projects.workspace_id: ON DELETE CASCADE -> ON DELETE RESTRICT (constraint found by its columns).
DO $$
DECLARE
    fk record;
    found integer := 0;
BEGIN
    FOR fk IN
        SELECT c.conname, a.attname
        FROM pg_constraint c
        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
        WHERE c.contype = 'f'
          AND c.conrelid = 'clip_projects'::regclass
          AND c.confrelid = 'workspaces'::regclass
    LOOP
        found := found + 1;
        RAISE NOTICE 'V30: clip_projects.% -> workspaces: % becomes ON DELETE RESTRICT', fk.attname, fk.conname;
        EXECUTE format('ALTER TABLE clip_projects DROP CONSTRAINT %I', fk.conname);
        EXECUTE format('ALTER TABLE clip_projects ADD CONSTRAINT %I FOREIGN KEY (%I) REFERENCES workspaces (id) ON DELETE RESTRICT',
            fk.conname, fk.attname);
    END LOOP;
    IF found = 0 THEN
        RAISE EXCEPTION 'V30: no foreign key from clip_projects to workspaces; check the schema before going on';
    END IF;
END $$;

-- 3. After: expect every workspace ACTIVE and confdeltype 'r' (RESTRICT).
SELECT status, count(*) FROM workspaces GROUP BY status;
SELECT c.conname, c.confdeltype
FROM pg_constraint c
WHERE c.contype = 'f' AND c.conrelid = 'clip_projects'::regclass AND c.confrelid = 'workspaces'::regclass;

COMMIT;

-- Rollback (only while every workspace is still ACTIVE; the backend with V30 must be undeployed first):
-- BEGIN;
-- ALTER TABLE workspaces DROP CONSTRAINT IF EXISTS workspaces_status_check;
-- ALTER TABLE workspaces DROP COLUMN IF EXISTS status_changed_at, DROP COLUMN IF EXISTS status_changed_by,
--     DROP COLUMN IF EXISTS status_reason, DROP COLUMN IF EXISTS status;
-- -- Put the foreign key back to CASCADE, under the name printed by step 0:
-- -- ALTER TABLE clip_projects DROP CONSTRAINT <name>;
-- -- ALTER TABLE clip_projects ADD CONSTRAINT <name> FOREIGN KEY (workspace_id) REFERENCES workspaces (id) ON DELETE CASCADE;
-- COMMIT;
