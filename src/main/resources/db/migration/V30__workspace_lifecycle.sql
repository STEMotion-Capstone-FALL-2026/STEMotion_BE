-- V30: a workspace is never deleted; it has a lifecycle instead (BR-NEW-D, temporary label).
--
-- 1. workspaces.status ACTIVE | INACTIVE | ARCHIVED, with the reason, actor and time of the last
--    change. Existing workspaces become ACTIVE. status_changed_by holds a user id without a
--    foreign key, like the V27/V28 tables, so the migration works whether users.id is varchar or
--    uuid on the target database.
-- 2. clip_projects.workspace_id moves from ON DELETE CASCADE to ON DELETE RESTRICT, so not even a
--    hand-written DELETE on workspaces can wipe the production data of its projects. The
--    constraint is found by its columns in pg_constraint, never by a guessed name.
--    workspace_members keeps its CASCADE: seats are configuration, and the API no longer deletes
--    workspaces.
--
-- Rollback (by hand, only before any workspace has left ACTIVE):
--   ALTER TABLE workspaces DROP CONSTRAINT IF EXISTS workspaces_status_check;
--   ALTER TABLE workspaces DROP COLUMN IF EXISTS status_changed_at, DROP COLUMN IF EXISTS status_changed_by,
--       DROP COLUMN IF EXISTS status_reason, DROP COLUMN IF EXISTS status;
--   -- then recreate the clip_projects -> workspaces foreign key with ON DELETE CASCADE under the
--   -- name this migration printed.

ALTER TABLE workspaces ADD COLUMN IF NOT EXISTS status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE workspaces DROP CONSTRAINT IF EXISTS workspaces_status_check;
ALTER TABLE workspaces ADD CONSTRAINT workspaces_status_check CHECK (status IN ('ACTIVE', 'INACTIVE', 'ARCHIVED'));
ALTER TABLE workspaces ADD COLUMN IF NOT EXISTS status_reason TEXT;
ALTER TABLE workspaces ADD COLUMN IF NOT EXISTS status_changed_by VARCHAR(36);
ALTER TABLE workspaces ADD COLUMN IF NOT EXISTS status_changed_at TIMESTAMP(6);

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
