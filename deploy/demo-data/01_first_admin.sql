-- Demo data, step 1 of 2: the first Admin account of an empty installation.
-- STEMotion has no self-registration: the Admin provisions every other account, so the first Admin
-- must be written to the database once (Report 6, installation step 7). Step 2 (seed_demo.py) creates
-- the rest of the demo data through the API.
--
-- Run after the core API has applied the migrations (V1 to V39), with psql:
--   psql "<connection string>" -v admin_password='<password of at least 8 characters>' -f 01_first_admin.sql
-- The password is hashed here with bcrypt (pgcrypto), the format the core API checks; it is never stored
-- in this file. The script changes nothing when the account demo.admin already exists.
\set ON_ERROR_STOP on
\if :{?admin_password}
\else
  \echo 'Missing password: add -v admin_password=... (at least 8 characters).'
  \quit
\endif
SELECT length(:'admin_password') >= 8 AS password_ok \gset
\if :password_ok
\else
  \echo 'The password must have at least 8 characters.'
  \quit
\endif

CREATE EXTENSION IF NOT EXISTS pgcrypto;

BEGIN;
-- role is the legacy role column, still read by older import checks; system_role grants the rights.
INSERT INTO users (id, created_at, updated_at, full_name, display_name, username, password_hash,
                   role, system_role, status, must_change_password, auth_version, version)
SELECT '5e3d0a1c-7d2b-4c1e-9a10-000000000001', now(), now(), 'Demo Admin', 'Demo Admin', 'demo.admin',
       crypt(:'admin_password', gen_salt('bf', 10)), 'ADMIN', 'ADMIN', 'ACTIVE', false, 0, 0
WHERE NOT EXISTS (SELECT 1 FROM users WHERE username = 'demo.admin');

SELECT username, role, system_role, status, must_change_password FROM users WHERE username = 'demo.admin';
COMMIT;
