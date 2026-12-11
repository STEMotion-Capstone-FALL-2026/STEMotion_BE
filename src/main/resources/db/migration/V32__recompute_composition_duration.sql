-- V32: recompute clip_projects.total_duration_seconds from the saved production composition.
--
-- Before 11/12/2026 (STEMotion_BE#30) saving a composition or applying measured narration
-- durations did not update the project's total, so project cards and studio headers kept the
-- script's original length. The service now recomputes it on every save; this backfills the
-- projects saved before that fix.
--
-- Same rule as CompositionService.applyTotalDuration + ScriptService.durationSeconds:
--   * the composition of the project's current script version (is_current, else the highest
--     version_no);
--   * frames = sum of each scene's durationInFrames (a missing or non-numeric value counts as 0);
--   * seconds = round half up of frames / fps, fps defaulting to 30 when not positive.
-- A composition whose scenes sum to 0 frames is skipped, keeping the stored total: that is a
-- damaged or empty composition, not a real length.
--
-- Only total_duration_seconds changes; updated_at is left alone so the dashboard order stays.
-- Re-running it is harmless (same result). Rollback: not needed and not possible exactly; the
-- old totals were wrong and the next composition save recomputes the same value anyway.

WITH current_version AS (
    SELECT DISTINCT ON (project_id) id, project_id
    FROM script_versions
    ORDER BY project_id, is_current DESC, version_no DESC
),
measured AS (
    SELECT v.project_id,
           SUM(CASE WHEN jsonb_typeof(scene -> 'durationInFrames') = 'number'
                    THEN trunc((scene ->> 'durationInFrames')::numeric)
                    ELSE 0 END) AS frames
    FROM compositions c
    JOIN current_version v ON v.id = c.script_version_id
    CROSS JOIN LATERAL jsonb_array_elements(
        CASE WHEN jsonb_typeof(c.scenes::jsonb) = 'array' THEN c.scenes::jsonb ELSE '[]'::jsonb END) AS scene
    GROUP BY v.project_id
)
UPDATE clip_projects p
SET total_duration_seconds = floor(m.frames / (CASE WHEN p.fps > 0 THEN p.fps ELSE 30 END) + 0.5)::integer
FROM measured m
WHERE m.project_id = p.id
  AND m.frames > 0
  AND p.total_duration_seconds IS DISTINCT FROM
      floor(m.frames / (CASE WHEN p.fps > 0 THEN p.fps ELSE 30 END) + 0.5)::integer;
