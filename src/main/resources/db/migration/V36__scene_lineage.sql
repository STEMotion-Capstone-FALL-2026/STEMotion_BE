-- V36: remember which scene a scene was copied from.
--
-- Returning a script opens a new version whose scenes are copies with new ids. Until now nothing
-- linked a copy to its original, so review notes written on version 1 were attached to scenes
-- nobody could open any more: the writer did not see them, and an open one blocked the approval
-- of the clip for ever. lineage_id is the id of the first scene of the chain; NULL means the
-- scene is itself the first one.
--
-- No foreign key, like V27/V28/V30/V31/V33: production ids are UUID while this repository's schema
-- uses VARCHAR(36), so ids are compared as text.
--
-- The backfill links a scene to the one at the same position in the previous version, only when the
-- title or the narration is still the same. Anything less certain is left NULL. It changes no other
-- column, so the dashboard order stays, and running it again gives the same result.
--
-- Rollback (by hand): ALTER TABLE scenes DROP COLUMN IF EXISTS lineage_id;

ALTER TABLE scenes ADD COLUMN IF NOT EXISTS lineage_id VARCHAR(36);

WITH RECURSIVE linked AS (
    SELECT s.id::text AS id, p.id::text AS parent_id
    FROM scenes s
    JOIN script_versions v ON v.id = s.version_id
    JOIN script_versions pv ON pv.project_id = v.project_id AND pv.version_no = v.version_no - 1
    JOIN scenes p ON p.version_id = pv.id AND p.order_no = s.order_no
    WHERE s.title = p.title
       OR (COALESCE(s.narration, '') <> '' AND s.narration = p.narration)
),
chain AS (
    SELECT id, parent_id, 1 AS depth FROM linked
    UNION ALL
    SELECT c.id, l.parent_id, c.depth + 1
    FROM chain c JOIN linked l ON l.id = c.parent_id
),
root AS (
    SELECT DISTINCT ON (id) id, parent_id FROM chain ORDER BY id, depth DESC
)
UPDATE scenes s SET lineage_id = r.parent_id
FROM root r
WHERE r.id = s.id::text AND s.lineage_id IS NULL;
