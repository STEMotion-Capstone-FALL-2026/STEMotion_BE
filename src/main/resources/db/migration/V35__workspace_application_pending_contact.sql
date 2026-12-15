-- V35: at most one PENDING workspace application per contact Gmail. The service checks first, but
-- two forms sent at the same moment both pass that check; this index refuses the second, and the
-- service answers 409 as for any second pending application. Refused or approved applications
-- are not covered, so the contact may apply again later.
--
-- Production runs with Flyway off: apply this file by hand. The back end starts without it (schema
-- validation does not check indexes); until it is applied the race stays open.
-- Rollback (by hand): DROP INDEX IF EXISTS uk_workspace_applications_pending_contact;

CREATE UNIQUE INDEX IF NOT EXISTS uk_workspace_applications_pending_contact
    ON workspace_applications (contact_email) WHERE status = 'PENDING';
