package com.stemotion.domain.production.service;

import com.stemotion.core.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Whether every narrated scene of a composition has captions timed from its real TTS audio.
 *
 * <p>A web-player review has no MP4: the reviewer sees the composition with its captionWords,
 * which only "sync durations" writes (TTS by the worker, then forced alignment of the known
 * narration). Forced alignment returns exactly the narration's characters, so captions whose
 * text no longer matches the narration were measured before the narration was edited.
 */
public final class NarrationSync {

    public static final String NOT_SYNCED = "NARRATION_NOT_SYNCED";

    private NarrationSync() {}

    /** 1-based positions of the narrated scenes whose captions are missing or out of date. */
    public static List<Integer> unsyncedScenes(List<Map<String, Object>> scenes) {
        List<Integer> unsynced = new ArrayList<>();
        for (int i = 0; i < scenes.size(); i++) {
            Map<String, Object> scene = scenes.get(i);
            String narration = scene.get("narration") instanceof String text ? squeeze(text) : "";
            if (narration.isEmpty()) continue;
            if (!narration.equals(captionText(scene.get("captionWords")))) unsynced.add(i + 1);
        }
        return unsynced;
    }

    /** Refuses a review of scenes without synced narration, naming them for the producer. */
    public static void requireSynced(List<Map<String, Object>> scenes) {
        List<Integer> unsynced = unsyncedScenes(scenes);
        if (unsynced.isEmpty()) return;
        String list = String.join(", ", unsynced.stream().map(String::valueOf).toList());
        throw new ApiException(HttpStatus.BAD_REQUEST, NOT_SYNCED,
            "Còn " + unsynced.size() + " cảnh chưa có giọng đọc và phụ đề khớp lời thoại (cảnh " + list
                + "). Bấm \"Đồng bộ thời lượng theo giọng đọc\" rồi gửi duyệt lại.",
            Map.of("scenes", unsynced));
    }

    /** The captions' words joined, or null when there are none. */
    private static String captionText(Object captionWords) {
        if (!(captionWords instanceof List<?> words) || words.isEmpty()) return null;
        StringBuilder text = new StringBuilder();
        for (Object word : words) {
            if (!(word instanceof Map<?, ?> map) || !(map.get("text") instanceof String part)) return null;
            text.append(part);
        }
        return squeeze(text.toString());
    }

    private static String squeeze(String text) {
        return text.replaceAll("\\s+", "");
    }
}
