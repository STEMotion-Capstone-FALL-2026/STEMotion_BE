-- V34: workspace applications. An organisation applies for a workspace from the public form;
-- an administrator approves (its Gmail addresses go on the Google login whitelist) or refuses,
-- and later creates the workspace from the application. Sending an application grants nothing.
--
-- reviewed_by and workspace_id hold ids without foreign keys, like V27/V28/V30/V31/V33,
-- because production ids are UUID while this repository's schema uses VARCHAR(36).
--
-- Production runs with Flyway off: apply this file by hand before deploying the back end.
-- Rollback (by hand): DROP TABLE IF EXISTS workspace_application_members; DROP TABLE IF EXISTS workspace_applications;

CREATE TABLE IF NOT EXISTS workspace_applications (
    id                UUID          PRIMARY KEY,
    organization_name VARCHAR(200)  NOT NULL,
    team_name         VARCHAR(120)  NOT NULL,
    contact_name      VARCHAR(120)  NOT NULL,
    contact_email     VARCHAR(254)  NOT NULL,
    contact_phone     VARCHAR(20)   NOT NULL,
    purpose           VARCHAR(1000) NOT NULL,
    status            VARCHAR(24)   NOT NULL
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WORKSPACE_CREATED')),
    reject_reason     VARCHAR(500),
    reviewed_by       VARCHAR(36),
    reviewed_at       TIMESTAMP,
    workspace_id      VARCHAR(36),
    version           BIGINT        NOT NULL DEFAULT 0,
    created_at        TIMESTAMP     NOT NULL,
    updated_at        TIMESTAMP     NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_workspace_applications_status
    ON workspace_applications (status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_workspace_applications_contact
    ON workspace_applications (contact_email);

CREATE TABLE IF NOT EXISTS workspace_application_members (
    id             UUID         PRIMARY KEY,
    application_id UUID         NOT NULL REFERENCES workspace_applications (id) ON DELETE CASCADE,
    position       INTEGER      NOT NULL,
    full_name      VARCHAR(120) NOT NULL,
    email          VARCHAR(254) NOT NULL,
    role           VARCHAR(16)  NOT NULL CHECK (role IN ('WRITER', 'REVIEWER', 'PRODUCER')),
    contact        BOOLEAN      NOT NULL,
    created_at     TIMESTAMP    NOT NULL,
    updated_at     TIMESTAMP    NOT NULL,
    CONSTRAINT uk_workspace_application_member_email UNIQUE (application_id, email)
);
