package com.stemotion.domain.stem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The part of a STEM brief that the video shows on screen (FE remotion/stem/StemLayer): the
 * S-T-E-M chip of every scene, the STEM opening card on the first scene and the STEM summary on
 * the last one. It only carries learner-facing text, trimmed so a long brief cannot overflow a
 * frame. The FE builds the same shape for the studio preview (remotion/stem/stemOverlay.ts).
 */
public final class StemVideoOverlay {
    public static final int VERSION = 1;
    static final int MAX_TEXT = 140;
    static final int MAX_OBJECTIVES = 3;
    static final int MAX_PER_SCENE = 4;
    private static final List<String> ORDER = List.of("S", "T", "E", "M");

    private StemVideoOverlay() {}

    /** Null when the brief gives the video nothing to show. */
    public static Map<String, Object> of(StemDtos.Brief brief, List<StemDtos.Evidence> evidence) {
        if (brief == null) return null;
        Map<String, Object> overlay = new LinkedHashMap<>();
        overlay.put("v", VERSION);
        StemDtos.ContextEntry primary = brief.context() == null ? null : brief.context().primary();
        overlay.put("context", primary == null ? null : primary.key());
        overlay.put("scope", clip(brief.scopeOfClip()));

        List<String> objectives = new ArrayList<>();
        for (StemDtos.Objective o : brief.objectives()) {
            String text = clip(o == null ? null : o.learnerAction());
            if (text != null && objectives.size() < MAX_OBJECTIVES) objectives.add(text);
        }
        overlay.put("objectives", objectives);

        List<Map<String, Object>> contributions = new ArrayList<>();
        for (String component : ORDER) {
            for (StemDtos.Contribution c : brief.contributions()) {
                if (c != null && component.equals(c.component())) {
                    contributions.add(part(component, c.explanation()));
                    break;
                }
            }
        }
        overlay.put("contributions", contributions);

        StemDtos.Task task = brief.studentTasks().stream()
            .filter(t -> t != null && clip(t.learnerAction()) != null).findFirst().orElse(null);
        if (task == null) {
            overlay.put("task", null);
        } else {
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("action", clip(task.learnerAction()));
            t.put("materials", clip(task.materials()));
            t.put("safety", clip(task.safety()));
            overlay.put("task", t);
        }
        overlay.put("safety", clip(brief.safetyNotes()));

        Map<String, List<Map<String, Object>>> scenes = new LinkedHashMap<>();
        if (evidence != null) {
            for (StemDtos.Evidence e : evidence) {
                if (e == null || e.sceneId() == null || !ORDER.contains(e.component())) continue;
                List<Map<String, Object>> list = scenes.computeIfAbsent(e.sceneId(), k -> new ArrayList<>());
                boolean seen = list.stream().anyMatch(p -> e.component().equals(p.get("component")));
                if (!seen && list.size() < MAX_PER_SCENE) list.add(part(e.component(), e.explanation()));
            }
        }
        scenes.values().forEach(list -> list.sort((a, b) ->
            ORDER.indexOf((String) a.get("component")) - ORDER.indexOf((String) b.get("component"))));
        overlay.put("scenes", scenes);

        boolean empty = objectives.isEmpty() && contributions.isEmpty() && scenes.isEmpty()
            && overlay.get("scope") == null && task == null;
        return empty ? null : overlay;
    }

    private static Map<String, Object> part(String component, String explanation) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("component", component);
        p.put("explanation", clip(explanation));
        return p;
    }

    /** Trimmed single-line text of at most MAX_TEXT characters, or null when blank. */
    static String clip(String text) {
        if (text == null) return null;
        String flat = text.replaceAll("\\s+", " ").trim();
        if (flat.isEmpty()) return null;
        if (flat.codePointCount(0, flat.length()) <= MAX_TEXT) return flat;
        int end = flat.offsetByCodePoints(0, MAX_TEXT - 1);
        return flat.substring(0, end).trim() + "…";
    }
}
