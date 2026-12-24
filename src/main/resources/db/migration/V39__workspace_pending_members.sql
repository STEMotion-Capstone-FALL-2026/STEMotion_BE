-- V39: seats waiting for a person's first Google sign-in.
--
-- The Leader adds people to their own workspace by Gmail, and approving an application opens its
-- workspace at once. Someone without an account has nothing to seat yet: the row waits here and
-- becomes a workspace_members row, in the sign-in transaction, the first time they sign in.
-- Nobody has to come back to add them.
--
-- workspace_id and invited_by hold ids without foreign keys, like V27/V28/V30/V31/V33/V34, because
-- production ids are UUID while this repository's schema uses VARCHAR(36). A workspace is never
-- deleted (BR-NEW-D), so a row cannot lose its workspace.
--
-- Production runs with Flyway off: apply this file by hand before deploying the back end.
-- Changes no existing data; safe to run again.
-- Rollback (by hand): DROP TABLE IF EXISTS workspace_pending_members;

CREATE TABLE IF NOT EXISTS workspace_pending_members (
    id           UUID         PRIMARY KEY,
    workspace_id VARCHAR(36)  NOT NULL,
    full_name    VARCHAR(120),
    email        VARCHAR(254) NOT NULL,
    role         VARCHAR(16)  NOT NULL CHECK (role IN ('WRITER', 'REVIEWER', 'PRODUCER')),
    leader       BOOLEAN      NOT NULL DEFAULT FALSE,
    invited_by   VARCHAR(36)  NOT NULL,
    created_at   TIMESTAMP    NOT NULL,
    updated_at   TIMESTAMP    NOT NULL,
    CONSTRAINT uk_workspace_pending_member UNIQUE (workspace_id, email)
);

CREATE INDEX IF NOT EXISTS idx_workspace_pending_members_email ON workspace_pending_members (email);

-- Gmail addresses: only the back end (the table's owner) reads them, never Supabase's public API.
ALTER TABLE workspace_pending_members ENABLE ROW LEVEL SECURITY;
