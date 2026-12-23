-- V38: what people need to know about a file before they open it.
--
-- clips: size, picture size and frame rate of the finished MP4, reported by the render worker from the
-- file itself (duration_sec exists since V10). They were read from the worker on every view, so they
-- disappeared whenever it was off. Clips rendered before this stay NULL; their size is filled in the
-- first time the worker answers.
--
-- feedback_comments: the one file a note or a reply may carry. The bytes are kept by the render worker
-- (MinIO, or its disk) under attachment_key; the API hands them out only to members of the project.
--
-- Production runs with Flyway off: apply this file by hand before deploying the back end.
-- Changes no existing data; safe to run again.
--
-- Rollback (by hand):
--   ALTER TABLE clips DROP COLUMN IF EXISTS file_size_bytes, DROP COLUMN IF EXISTS width,
--     DROP COLUMN IF EXISTS height, DROP COLUMN IF EXISTS fps;
--   ALTER TABLE feedback_comments DROP COLUMN IF EXISTS attachment_name, DROP COLUMN IF EXISTS attachment_type,
--     DROP COLUMN IF EXISTS attachment_size, DROP COLUMN IF EXISTS attachment_key;

ALTER TABLE clips ADD COLUMN IF NOT EXISTS file_size_bytes BIGINT;
ALTER TABLE clips ADD COLUMN IF NOT EXISTS width INTEGER;
ALTER TABLE clips ADD COLUMN IF NOT EXISTS height INTEGER;
ALTER TABLE clips ADD COLUMN IF NOT EXISTS fps INTEGER;

ALTER TABLE feedback_comments ADD COLUMN IF NOT EXISTS attachment_name VARCHAR(255);
ALTER TABLE feedback_comments ADD COLUMN IF NOT EXISTS attachment_type VARCHAR(100);
ALTER TABLE feedback_comments ADD COLUMN IF NOT EXISTS attachment_size BIGINT;
ALTER TABLE feedback_comments ADD COLUMN IF NOT EXISTS attachment_key VARCHAR(64);
