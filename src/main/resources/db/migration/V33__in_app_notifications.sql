-- V33: in-app notifications. Each member hears when work reaches their role
-- (a script or clip waits for review, a decision, a render outcome, a publication).
--
-- recipient_id, actor_id and project_id hold ids without foreign keys, like V27/V28/V30/V31,
-- because production ids are UUID while this repository's schema uses VARCHAR(36).
-- Rows are written after the change that caused them commits; a missing table only loses
-- the notice, never the change.
--
-- Rollback (by hand): DROP TABLE IF EXISTS app_notifications;

CREATE TABLE IF NOT EXISTS app_notifications (
    id           VARCHAR(36)   PRIMARY KEY,
    recipient_id VARCHAR(36)   NOT NULL,
    actor_id     VARCHAR(36),
    project_id   VARCHAR(36),
    type         VARCHAR(40)   NOT NULL,
    title        VARCHAR(200)  NOT NULL,
    body         VARCHAR(1000),
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at      TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_app_notifications_inbox
    ON app_notifications (recipient_id, created_at DESC);
