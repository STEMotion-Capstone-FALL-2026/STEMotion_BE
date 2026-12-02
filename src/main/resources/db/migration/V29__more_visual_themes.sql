-- V29__more_visual_themes.sql
-- The producer's theme picker offers nine themes, but V20 only allowed five, so chalkboard,
-- daylight, blueprint and solar were saved as a fallback theme and the rendered MP4 did not
-- match the preview. This allows them, plus the new "notebook" theme ("Sổ tay STEM": paper,
-- ink outlines and a marker highlight). Must match VisualThemes.ALL and the FE VISUAL_THEME_IDS.
-- Idempotent: it only swaps two CHECK constraints.

ALTER TABLE compositions DROP CONSTRAINT IF EXISTS compositions_visual_theme_check;
ALTER TABLE compositions ADD CONSTRAINT compositions_visual_theme_check
    CHECK (visual_theme IN ('default', 'cyber', 'emerald', 'sunset', 'academic',
                            'chalkboard', 'daylight', 'blueprint', 'solar', 'notebook'));

ALTER TABLE remotion_templates DROP CONSTRAINT IF EXISTS remotion_templates_default_visual_theme_check;
ALTER TABLE remotion_templates ADD CONSTRAINT remotion_templates_default_visual_theme_check
    CHECK (default_visual_theme IS NULL
        OR default_visual_theme IN ('default', 'cyber', 'emerald', 'sunset', 'academic',
                                    'chalkboard', 'daylight', 'blueprint', 'solar', 'notebook'));
