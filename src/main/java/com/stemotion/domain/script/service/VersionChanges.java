package com.stemotion.domain.script.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.stemotion.domain.script.entity.Scene;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What the writer did to the scenes between two versions of a script.
 *
 * <p>A returned script is copied with new scene ids, so scenes are paired by {@link Scene#lineage()}.
 * Scenes that only shifted because another was added or removed before them have not changed.
 */
final class VersionChanges {

    /** Computed from the narration or by the app, never something the writer decided. */
    private static final List<String> DERIVED = List.of("id", "type", "title", "narration", "durationInFrames",
        "orderNo", "motionVersion", "narrationAudioUrl", "captionWords");

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Positions are 1-based; the side a scene does not exist on is null. */
    record Change(Integer beforeNo, Scene before, Integer afterNo, Scene after, boolean moved) {}

    private VersionChanges() {}

    static List<Change> between(List<Scene> before, List<Scene> after) {
        Map<String, Integer> beforeByLineage = new HashMap<>();
        for (int i = 0; i < before.size(); i++) beforeByLineage.putIfAbsent(before.get(i).lineage(), i);

        int[] source = new int[after.size()];
        boolean[] kept = new boolean[before.size()];
        for (int i = 0; i < after.size(); i++) {
            Integer match = beforeByLineage.remove(after.get(i).lineage());
            source[i] = match == null ? -1 : match;
            if (match != null) kept[match] = true;
        }

        boolean[] inOrder = longestRunInOrder(source);
        List<Change> changes = new ArrayList<>();
        for (int i = 0; i < before.size(); i++) {
            if (!kept[i]) changes.add(new Change(i + 1, before.get(i), null, null, false));
        }
        for (int i = 0; i < after.size(); i++) {
            if (source[i] < 0) {
                changes.add(new Change(null, null, i + 1, after.get(i), false));
                continue;
            }
            Scene old = before.get(source[i]);
            if (!inOrder[i] || !sameContent(old, after.get(i))) {
                changes.add(new Change(source[i] + 1, old, i + 1, after.get(i), !inOrder[i]));
            }
        }
        changes.sort(Comparator.comparingInt(c -> c.afterNo() == null ? c.beforeNo() : c.afterNo()));
        return changes;
    }

    /** The fewest scenes count as moved: those outside the longest run that kept its order. */
    private static boolean[] longestRunInOrder(int[] source) {
        int[] length = new int[source.length];
        int[] previous = new int[source.length];
        Arrays.fill(previous, -1);
        int end = -1;
        for (int i = 0; i < source.length; i++) {
            if (source[i] < 0) continue;
            length[i] = 1;
            for (int j = 0; j < i; j++) {
                if (source[j] >= 0 && source[j] < source[i] && length[j] + 1 > length[i]) {
                    length[i] = length[j] + 1;
                    previous[i] = j;
                }
            }
            if (end < 0 || length[i] > length[end]) end = i;
        }
        boolean[] inOrder = new boolean[source.length];
        for (int i = end; i >= 0; i = previous[i]) inOrder[i] = true;
        return inOrder;
    }

    private static boolean sameContent(Scene a, Scene b) {
        return a.getSceneType() == b.getSceneType()
            && Objects.equals(a.getTitle(), b.getTitle())
            && Objects.requireNonNullElse(a.getNarration(), "").equals(Objects.requireNonNullElse(b.getNarration(), ""))
            && props(a).equals(VersionChanges::compareNumbers, props(b));
    }

    private static JsonNode props(Scene scene) {
        String json = scene.getProps();
        if (json == null || json.isBlank()) return JSON.createObjectNode();
        try {
            JsonNode node = JSON.readTree(json);
            if (node instanceof ObjectNode object) object.remove(DERIVED);
            return node;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored scene props are not valid JSON: " + scene.getId(), e);
        }
    }

    /** 10 and 10.0 are the same number: a browser sends back whole decimals without the fraction. */
    private static int compareNumbers(JsonNode a, JsonNode b) {
        if (a.isNumber() && b.isNumber()) return a.decimalValue().compareTo(b.decimalValue());
        return a.equals(b) ? 0 : 1;
    }
}
