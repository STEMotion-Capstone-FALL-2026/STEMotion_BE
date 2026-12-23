-- The curriculum requirement ("yêu cầu cần đạt") a project teaches; it decides the project's grade and
-- subject. The requirements themselves ship with the application (curriculum/gdpt2018.v1.json), so this
-- is the code of one of them, not a foreign key.
--
-- Projects and proposals made before this stay NULL and are shown as "Chưa đối chiếu chương trình".
-- Changes no existing data; safe to run again.
--
-- Rollback (by hand): ALTER TABLE clip_projects DROP COLUMN IF EXISTS curriculum_code;
--                     ALTER TABLE project_proposals DROP COLUMN IF EXISTS curriculum_code;

ALTER TABLE clip_projects ADD COLUMN IF NOT EXISTS curriculum_code VARCHAR(32);
ALTER TABLE project_proposals ADD COLUMN IF NOT EXISTS curriculum_code VARCHAR(32);
