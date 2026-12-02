package com.stemotion.domain.stem;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The STEM text the rendered video shows: learner-facing, ordered S-T-E-M, trimmed, null when empty. */
class StemVideoOverlayTest {

    private static StemDtos.Brief brief(List<StemDtos.Objective> objectives, List<StemDtos.Task> tasks,
                                        List<StemDtos.Contribution> contributions, String scope) {
        return new StemDtos.Brief(null, null, "GRADE_8", List.of("PHYSICS"), List.of(), scope,
            new StemDtos.UsageContext(new StemDtos.ContextEntry("IN_CLASS_SCREEN", null, null), List.of()),
            List.of("DEPARTMENT_LIBRARY"), objectives, tasks, contributions, "Không chạm vào nguồn điện", null);
    }

    @Test
    @SuppressWarnings("unchecked")
    void keepsLearnerTextInStemOrderAndGroupsEvidenceByScene() {
        var objectives = List.of(
            new StemDtos.Objective("o1", null, "Giải thích vì sao quả bóng nảy", null),
            new StemDtos.Objective("o2", null, "  ", null),
            new StemDtos.Objective("o3", null, "Đo độ cao nảy", null),
            new StemDtos.Objective("o4", null, "Vẽ đồ thị", null),
            new StemDtos.Objective("o5", null, "Mục tiêu thứ tư không hiện", null));
        var tasks = List.of(new StemDtos.Task("t1", "Thả bóng ở 3 độ cao", null, "Bóng, thước", "Đeo kính", null, null));
        var contributions = List.of(
            new StemDtos.Contribution("M", "Tỉ số độ cao", List.of(), List.of()),
            new StemDtos.Contribution("S", "Năng lượng", List.of(), List.of()));
        var evidence = List.of(
            new StemDtos.Evidence("e1", "scene-2", null, null, "M", "Tính tỉ số"),
            new StemDtos.Evidence("e2", "scene-2", null, null, "S", "Thế năng"),
            new StemDtos.Evidence("e3", "scene-2", null, null, "S", "trùng thành phần"),
            new StemDtos.Evidence("e4", null, "t1", null, "E", "không gắn cảnh"),
            new StemDtos.Evidence("e5", "scene-3", null, null, "X", "thành phần lạ"));

        Map<String, Object> overlay = StemVideoOverlay.of(brief(objectives, tasks, contributions, "Bóng nảy"), evidence);

        assertThat(overlay).containsEntry("v", 1).containsEntry("context", "IN_CLASS_SCREEN")
            .containsEntry("scope", "Bóng nảy").containsEntry("safety", "Không chạm vào nguồn điện");
        assertThat((List<String>) overlay.get("objectives"))
            .containsExactly("Giải thích vì sao quả bóng nảy", "Đo độ cao nảy", "Vẽ đồ thị");
        assertThat((List<Map<String, Object>>) overlay.get("contributions"))
            .extracting(c -> c.get("component")).containsExactly("S", "M");
        assertThat((Map<String, Object>) overlay.get("task"))
            .containsEntry("action", "Thả bóng ở 3 độ cao").containsEntry("materials", "Bóng, thước").containsEntry("safety", "Đeo kính");
        var scenes = (Map<String, List<Map<String, Object>>>) overlay.get("scenes");
        assertThat(scenes).containsOnlyKeys("scene-2");
        assertThat(scenes.get("scene-2")).extracting(p -> p.get("component")).containsExactly("S", "M");
        assertThat(scenes.get("scene-2").get(0)).containsEntry("explanation", "Thế năng");
    }

    @Test
    void returnsNullWithoutAnythingToShow() {
        assertThat(StemVideoOverlay.of(null, List.of())).isNull();
        assertThat(StemVideoOverlay.of(brief(List.of(), List.of(), List.of(), " "), List.of())).isNull();
    }

    @Test
    void clipsLongTextToOneLineWithinTheLimit() {
        String longText = "Học sinh " + "rất ".repeat(60) + "\n dài";
        String clipped = StemVideoOverlay.clip(longText);
        assertThat(clipped).doesNotContain("\n").endsWith("…");
        assertThat(clipped.codePointCount(0, clipped.length())).isLessThanOrEqualTo(StemVideoOverlay.MAX_TEXT);
        assertThat(StemVideoOverlay.clip("  a \t b  ")).isEqualTo("a b");
        assertThat(StemVideoOverlay.clip("   ")).isNull();
    }
}
