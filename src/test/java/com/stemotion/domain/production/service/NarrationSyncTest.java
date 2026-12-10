package com.stemotion.domain.production.service;

import com.stemotion.core.exception.ApiException;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NarrationSyncTest {

    private static Map<String, Object> scene(String narration, List<Map<String, Object>> captionWords) {
        Map<String, Object> scene = new HashMap<>();
        scene.put("narration", narration);
        if (captionWords != null) scene.put("captionWords", captionWords);
        return scene;
    }

    private static Map<String, Object> word(String text) {
        return Map.of("text", text, "start", 0.0, "end", 0.5);
    }

    @Test void scenesWhoseCaptionsSpellTheNarrationAreSynced() {
        var scenes = List.of(
            scene("Định luật Ôm.", List.of(word("Định"), word("luật"), word("Ôm."))),
            // Alignment may attach punctuation to its word or split it off; only the characters count.
            scene("U = I R", List.of(word("U"), word("="), word("IR"))));
        assertThat(NarrationSync.unsyncedScenes(scenes)).isEmpty();
        NarrationSync.requireSynced(scenes);
    }

    @Test void scenesWithoutNarrationNeedNoCaptions() {
        assertThat(NarrationSync.unsyncedScenes(List.of(scene(null, null), scene("   ", null)))).isEmpty();
    }

    @Test void missingEmptyOrMalformedCaptionsAreNotSynced() {
        var scenes = List.of(
            scene("Có lời thoại", null),
            scene("Có lời thoại", List.of()),
            scene("Có lời thoại", List.of(Map.of("start", 0.0))));
        assertThat(NarrationSync.unsyncedScenes(scenes)).containsExactly(1, 2, 3);
    }

    @Test void captionsOfAnEarlierNarrationAreOutOfDate() {
        // The producer edited the narration after syncing: the captions no longer match the voice.
        var scenes = List.of(
            scene("Định luật Ôm", List.of(word("Định"), word("luật"), word("Ôm"))),
            scene("Lời thoại đã sửa", List.of(word("Lời"), word("thoại"), word("cũ"))));
        assertThat(NarrationSync.unsyncedScenes(scenes)).containsExactly(2);
    }

    @Test void theRefusalNamesTheScenesInVietnamese() {
        var scenes = List.of(scene("Một", List.of(word("Một"))), scene("Hai", null), scene("Ba", null));
        assertThatThrownBy(() -> NarrationSync.requireSynced(scenes))
            .isInstanceOfSatisfying(ApiException.class, ex -> {
                assertThat(ex.getCode()).isEqualTo("NARRATION_NOT_SYNCED");
                assertThat(ex.getStatus().value()).isEqualTo(400);
                assertThat(ex.getMessage()).contains("Còn 2 cảnh").contains("cảnh 2, 3").contains("Đồng bộ thời lượng theo giọng đọc");
                assertThat(ex.getDetails()).containsEntry("scenes", List.of(2, 3));
            });
    }
}
