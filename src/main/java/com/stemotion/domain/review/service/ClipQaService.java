package com.stemotion.domain.review.service;

import com.stemotion.core.enums.StemEnums.SceneType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stemotion.domain.production.repository.ClipRepository;
import com.stemotion.domain.production.service.CompositionService;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.review.dto.QaDtos.QaCheck;
import com.stemotion.domain.review.dto.QaDtos.QaFinding;
import com.stemotion.domain.review.dto.QaDtos.QaReport;
import com.stemotion.domain.review.dto.QaDtos.QaSeverity;
import com.stemotion.domain.script.dto.SceneDtos.SceneResponse;
import com.stemotion.domain.script.entity.Scene;
import com.stemotion.domain.script.mapper.SceneMapper;
import com.stemotion.domain.script.service.ScriptService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Automated pre-publish QA from the project proposal: duration bounds,
 * narration pacing, on-screen text overflow and contrast readability.
 *
 * <p>Findings are advisory by default; only the checks that would produce a
 * clip unusable in a classroom are raised to FAIL and block publishing.
 */
@Service
@RequiredArgsConstructor
public class ClipQaService {

    /** A clip shorter than this reads as an accident rather than a lesson. */
    private static final int MIN_CLIP_SECONDS = 20;
    /**
     * Recommended maximum (BR-08). The proposal targets 60-90s clips; well past that loses
     * attention and renders slowly. Past it QA warns, it does not block: the team decides.
     */
    private static final int MAX_CLIP_SECONDS = 180;

    private static final int MIN_SCENE_FRAMES = 45;
    private static final int MAX_SCENE_FRAMES = 900;

    /** Vietnamese narration is read at roughly 2.2 words per second. */
    private static final double WORDS_PER_SECOND = 2.2;

    /** Beyond this a title wraps past the safe area of a 16:9 frame. */
    private static final int MAX_TITLE_CHARS = 70;
    private static final int MAX_ON_SCREEN_TEXT_CHARS = 220;

    /** WCAG AA for large text. */
    private static final double MIN_CONTRAST_RATIO = 3.0;

    private final ScriptService scriptService;
    private final SceneMapper sceneMapper;
    private final CompositionService compositionService;
    private final ClipRepository clipRepository;
    private final ObjectMapper objectMapper;
    @Autowired(required=false)
    private com.stemotion.domain.stem.StemArtifactService stemArtifacts;


    @Transactional(readOnly = true)
    public QaReport run(String projectId) {
        return run(projectId, true);
    }

    /**
     * QA of the composition itself, before any MP4 of it exists: what a reviewer approves in the
     * web player. A render of an earlier revision may still be the project's video, so nothing of
     * a render is read; the checks that need one (freshness, caption sync) run when it is published.
     */
    @Transactional(readOnly = true)
    public QaReport runOnComposition(String projectId) {
        return run(projectId, false);
    }

    private QaReport run(String projectId, boolean useRender) {
        ClipProject project = scriptService.getOrThrow(projectId);
        // The clip as rendered: the producer's composition when there is one.
        var version=scriptService.currentVersion(project);
        List<Scene> scenes = compositionService.renderScenes(version);
        Integer frozenFps=null;
        java.util.Map<String,String> evaluatedAgainst=null;
        java.util.Optional<com.stemotion.domain.production.entity.Clip> activeClip =
            useRender ? currentRenderedClip(project, version) : java.util.Optional.empty();
        if(useRender && stemArtifacts!=null && activeClip.isPresent()){
            var frozen=stemArtifacts.frozenScenes(activeClip.get());
            if(frozen.isArray()){
                frozenFps=activeClip.get().getRenderJob().getFps();
                evaluatedAgainst=stemArtifacts.frozenReference(activeClip.get());
                scenes=new ArrayList<>();
                for(var raw:frozen){
                    var props=((com.fasterxml.jackson.databind.node.ObjectNode)raw).deepCopy();
                    props.remove(java.util.List.of("id","type","title","narration","durationInFrames"));
                    Scene scene=Scene.builder().scriptVersion(version).orderNo(scenes.size()+1)
                        .sceneType(SceneType.valueOf(raw.path("type").asText())).title(raw.path("title").asText())
                        .narration(raw.path("narration").asText()).durationInFrames(raw.path("durationInFrames").asInt())
                        .props(props.toString()).build();scene.setId(raw.path("id").asText());scenes.add(scene);
                }
            }
        }

        List<QaFinding> findings = new ArrayList<>();
        int fps = frozenFps!=null?frozenFps:(project.getFps() == null || project.getFps() <= 0 ? 30 : project.getFps());

        checkStructure(scenes, findings);
        checkClipDuration(scenes, fps, findings);
        Map<String, MeasuredSpeech> renderedSpeech = useRender ? renderedSpeech(activeClip.orElse(null)) : Map.of();

        for (Scene scene : scenes) {
            SceneResponse dto = sceneMapper.toResponse(scene);
            double seconds = (double) scene.getDurationInFrames() / fps;

            checkSceneDuration(scene, findings);
            checkNarrationPacing(scene, dto, seconds, renderedSpeech, findings);
            checkTextOverflow(scene, dto, findings);
            checkContrast(scene, dto, findings);
        }

        if (useRender) {
            checkRenderFreshness(project, version, findings);
            checkCaptionSync(activeClip.orElse(null), findings);
        }

        long fails = findings.stream().filter(f -> f.severity() == QaSeverity.FAIL).count();
        long warns = findings.stream().filter(f -> f.severity() == QaSeverity.WARN).count();

        if (findings.isEmpty()) {
            findings.add(new QaFinding(
                QaCheck.SCENE_STRUCTURE, QaSeverity.PASS, null,
                "Tất cả kiểm tra tự động đều đạt.", null
            ));
        }

        return new QaReport(projectId, fails == 0, (int) fails, (int) warns, findings,evaluatedAgainst);
    }

    // ------------------------------------------------------------------ checks

    /** Captions may run past their scene by this much before it shows. */
    private static final double CAPTION_TOLERANCE_SEC = 0.05;

    /**
     * Caption/audio sync from the worker's Whisper alignment of the rendered
     * clip. Captions running past their scene fail; missing or partial
     * captions only warn, so clips rendered without Whisper can still ship.
     */
    private java.util.Optional<com.stemotion.domain.production.entity.Clip> currentRenderedClip(
            ClipProject project, com.stemotion.domain.script.entity.ScriptVersion version) {
        if (project.getVideoUrl() == null || version == null) return java.util.Optional.empty();
        var clips = clipRepository.findCurrentArtifacts(project.getId(), version.getId(), project.getVideoUrl());
        if (clips.size() != 1) return java.util.Optional.empty();
        var clip = clips.get(0);
        var input = compositionService.renderInput(version);
        if (clip.getRenderJob() != null && input != null
                && !java.util.Objects.equals(clip.getRenderJob().getCompositionRevision(), input.revision())) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(clip);
    }

    private boolean isRenderedClipStaleForRevision(
            ClipProject project, com.stemotion.domain.script.entity.ScriptVersion version) {
        if (project.getVideoUrl() == null || version == null) return false;
        var clips = clipRepository.findCurrentArtifacts(project.getId(), version.getId(), project.getVideoUrl());
        if (clips.size() != 1) return false;
        var clip = clips.get(0);
        var input = compositionService.renderInput(version);
        return clip.getRenderJob() != null && input != null
            && !java.util.Objects.equals(clip.getRenderJob().getCompositionRevision(), input.revision());
    }

    private void checkCaptionSync(com.stemotion.domain.production.entity.Clip activeClip, List<QaFinding> findings) {
        if (activeClip == null) return;
        JsonNode sync = null;
        try {
            String report = activeClip.getQaReport();
            if (report != null && !report.isBlank()) sync = objectMapper.readTree(report).path("captionSync");
        } catch (Exception ignored) {
            sync = null;
        }
        if (sync == null || sync.isMissingNode() || sync.isNull() || "UNAVAILABLE".equals(sync.path("status").asText())) {
            findings.add(new QaFinding(QaCheck.CAPTION_SYNC, QaSeverity.WARN, null,
                "Phụ đề của clip chưa được khớp với giọng đọc.",
                "Xem lại phụ đề khi duyệt video. Muốn khớp tự động thì bật tính năng này trên máy kết xuất rồi kết xuất lại."));
            return;
        }
        for (JsonNode scene : sync.path("scenes")) {
            String sceneId = scene.path("sceneId").asText(null);
            String status = scene.path("status").asText();
            if ("FAILED".equals(status)) {
                findings.add(new QaFinding(QaCheck.CAPTION_SYNC, QaSeverity.WARN, sceneId,
                    "Phân cảnh chưa căn được phụ đề: " + scene.path("error").asText("không rõ lý do"),
                    "Kiểm tra lời thoại có khớp với giọng đọc không, rồi kết xuất lại."));
                continue;
            }
            if (!"ALIGNED".equals(status)) continue;
            double sceneSec = scene.path("sceneSec").asDouble();
            double lastWordEnd = scene.path("lastWordEnd").asDouble();
            if (lastWordEnd > sceneSec + CAPTION_TOLERANCE_SEC) {
                findings.add(new QaFinding(QaCheck.CAPTION_SYNC, QaSeverity.FAIL, sceneId,
                    String.format("Phụ đề kéo dài %.1fs, quá thời lượng phân cảnh %.1fs.", lastWordEnd, sceneSec),
                    "Tăng thời lượng phân cảnh hoặc rút gọn lời thoại rồi kết xuất lại."));
            }
            int narrationWords = scene.path("narrationWords").asInt();
            int alignedWords = scene.path("alignedWords").asInt();
            if (narrationWords > 0 && alignedWords < narrationWords * 0.9) {
                findings.add(new QaFinding(QaCheck.CAPTION_SYNC, QaSeverity.WARN, sceneId,
                    "Phụ đề chỉ khớp " + alignedWords + "/" + narrationWords + " từ của lời thoại.",
                    "Kiểm tra lời thoại có khớp với giọng đọc không."));
            }
            int lowConfidence = scene.path("lowConfidenceWords").asInt();
            if (lowConfidence > 0) {
                findings.add(new QaFinding(QaCheck.CAPTION_SYNC, QaSeverity.WARN, sceneId,
                    lowConfidence + " từ trong phụ đề có thể chưa khớp giọng đọc (thường do cách viết khác, như tỉ/tỷ).",
                    "Xem lại phụ đề của phân cảnh này trước khi xuất bản."));
            }
        }
    }

    private void checkStructure(List<Scene> scenes, List<QaFinding> findings) {
        if (scenes.isEmpty()) {
            findings.add(new QaFinding(
                QaCheck.SCENE_STRUCTURE, QaSeverity.FAIL, null,
                "Kịch bản không có phân cảnh nào.",
                "Thêm ít nhất một phân cảnh trước khi xuất bản."
            ));
            return;
        }

        if (scenes.get(0).getSceneType() != SceneType.TITLE_HERO) {
            findings.add(new QaFinding(
                QaCheck.SCENE_STRUCTURE, QaSeverity.WARN, scenes.get(0).getId(),
                "Clip không mở đầu bằng phân cảnh tiêu đề.",
                "Thêm cảnh \"Mở đầu bài học\" ở đầu để học sinh nắm được chủ đề."
            ));
        }

        Scene last = scenes.get(scenes.size() - 1);
        if (last.getSceneType() != SceneType.OUTRO) {
            findings.add(new QaFinding(
                QaCheck.SCENE_STRUCTURE, QaSeverity.WARN, last.getId(),
                "Clip không kết thúc bằng phân cảnh tổng kết.",
                "Thêm cảnh \"Tổng kết bài học\" ở cuối để chốt lại nội dung và gợi ý bài tiếp theo."
            ));
        }
    }

    private void checkClipDuration(List<Scene> scenes, int fps, List<QaFinding> findings) {
        int totalFrames = scenes.stream()
            .mapToInt(s -> s.getDurationInFrames() == null ? 0 : s.getDurationInFrames())
            .sum();
        int totalSeconds = Math.round((float) totalFrames / fps);

        if (totalSeconds < MIN_CLIP_SECONDS) {
            findings.add(new QaFinding(
                QaCheck.DURATION_BOUNDS, QaSeverity.FAIL, null,
                "Clip chỉ dài %ds, ngắn hơn mức tối thiểu %ds.".formatted(totalSeconds, MIN_CLIP_SECONDS),
                "Kéo dài các phân cảnh hoặc bổ sung nội dung."
            ));
        } else if (totalSeconds > MAX_CLIP_SECONDS) {
            // BR-08: 180 s is a recommended maximum, so a longer clip gets a warning and can
            // still be approved and published. Only the 20 s minimum blocks.
            findings.add(new QaFinding(
                QaCheck.DURATION_BOUNDS, QaSeverity.WARN, null,
                "Clip dài %ds, vượt mức khuyến nghị %ds.".formatted(totalSeconds, MAX_CLIP_SECONDS),
                "Cân nhắc rút ngắn các phân cảnh hoặc tách thành nhiều clip ngắn."
            ));
        }
    }

    private void checkSceneDuration(Scene scene, List<QaFinding> findings) {
        int frames = scene.getDurationInFrames() == null ? 0 : scene.getDurationInFrames();

        if (frames < MIN_SCENE_FRAMES) {
            findings.add(new QaFinding(
                QaCheck.DURATION_BOUNDS, QaSeverity.FAIL, scene.getId(),
                "Phân cảnh \"%s\" chỉ dài %.1f giây, quá ngắn để đọc kịp.".formatted(scene.getTitle(), frames / 30.0),
                "Đặt tối thiểu %.1f giây.".formatted(MIN_SCENE_FRAMES / 30.0)
            ));
        } else if (frames > MAX_SCENE_FRAMES) {
            findings.add(new QaFinding(
                QaCheck.DURATION_BOUNDS, QaSeverity.WARN, scene.getId(),
                "Phân cảnh \"%s\" kéo dài %d giây.".formatted(scene.getTitle(), Math.round(frames / 30.0)),
                "Chia nhỏ phân cảnh để giữ nhịp bài giảng."
            ));
        }
    }

    /**
     * Stands in for the caption/audio sync check until TTS is wired: narration
     * that cannot be read inside the scene would desync any generated audio.
     */
    /**
     * Narration pacing. When the speech has been measured, that is the truth: the rendered clip's
     * Whisper timings (CAPTION_SYNC then reports any overrun), its TTS audio length when Whisper
     * could not align the scene, or the word timings a duration sync saved on the composition. Only unmeasured narration is estimated at WORDS_PER_SECOND, so a
     * scene timed from its real TTS audio is not failed by the estimate.
     */
    private void checkNarrationPacing(Scene scene, SceneResponse dto, double seconds,
                                      Map<String, MeasuredSpeech> renderedSpeech, List<QaFinding> findings) {
        String narration = scene.getNarration();
        if (narration == null || narration.isBlank()) {
            findings.add(new QaFinding(
                QaCheck.NARRATION_PACING, QaSeverity.WARN, scene.getId(),
                "Phân cảnh \"%s\" chưa có lời thoại.".formatted(scene.getTitle()),
                "Thêm lời thoại để giọng đọc AI có nội dung."
            ));
            return;
        }

        MeasuredSpeech measured = renderedSpeech.get(scene.getId());
        if (measured != null) {
            // An aligned scene's overrun is reported by CAPTION_SYNC. A scene Whisper could not
            // align is judged here by its TTS audio length against the scene as rendered.
            if (measured.fromAudio() && measured.endSec() > measured.sceneSec() + CAPTION_TOLERANCE_SEC) {
                findings.add(new QaFinding(
                    QaCheck.NARRATION_PACING, QaSeverity.FAIL, scene.getId(),
                    "Giọng đọc phân cảnh \"%s\" dài %.1fs nhưng phân cảnh trong video chỉ có %.1fs."
                        .formatted(scene.getTitle(), measured.endSec(), measured.sceneSec()),
                    "Tăng thời lượng phân cảnh hoặc rút gọn lời thoại rồi kết xuất lại."
                ));
            }
            return;
        }
        Double syncedEnd = lastWordEnd(dto.getFlattenedProps().get("captionWords"));
        if (syncedEnd != null) {
            if (syncedEnd > seconds + CAPTION_TOLERANCE_SEC) {
                findings.add(new QaFinding(
                    QaCheck.NARRATION_PACING, QaSeverity.FAIL, scene.getId(),
                    "Giọng đọc phân cảnh \"%s\" dài %.1fs nhưng phân cảnh chỉ có %.1fs."
                        .formatted(scene.getTitle(), syncedEnd, seconds),
                    "Đồng bộ thời lượng theo giọng đọc lại, hoặc rút gọn lời thoại."
                ));
            }
            return;
        }

        int words = narration.trim().split("\\s+").length;
        double neededSeconds = words / WORDS_PER_SECOND;

        if (neededSeconds > seconds) {
            findings.add(new QaFinding(
                QaCheck.NARRATION_PACING, QaSeverity.FAIL, scene.getId(),
                "Lời thoại phân cảnh \"%s\" cần ~%.1fs nhưng chỉ có %.1fs."
                    .formatted(scene.getTitle(), neededSeconds, seconds),
                "Rút gọn lời thoại hoặc tăng thời lượng lên ít nhất %d giây."
                    .formatted((int) Math.ceil(neededSeconds))
            ));
        } else if (neededSeconds < seconds * 0.3) {
            findings.add(new QaFinding(
                QaCheck.NARRATION_PACING, QaSeverity.WARN, scene.getId(),
                "Phân cảnh \"%s\" có nhiều khoảng lặng.".formatted(scene.getTitle()),
                "Giảm thời lượng hoặc bổ sung lời thoại."
            ));
        }
    }

    /** End of the last caption word, from a list of {text, start, end}; null when there is none. */
    private static Double lastWordEnd(Object captionWords) {
        if (!(captionWords instanceof List<?> words) || words.isEmpty()) return null;
        Double end = null;
        for (Object word : words) {
            if (word instanceof Map<?, ?> map && map.get("end") instanceof Number number) {
                end = end == null ? number.doubleValue() : Math.max(end, number.doubleValue());
            }
        }
        return end;
    }

    /**
     * Speech the render measured for one scene: where it ends and how long the scene is in the MP4.
     * fromAudio marks a scene Whisper could not align, measured by its TTS audio length instead.
     */
    private record MeasuredSpeech(double endSec, double sceneSec, boolean fromAudio) {}

    /**
     * Scenes whose speech the rendered clip measured. Whisper's last word end when it aligned the
     * scene; otherwise the length of the scene's TTS audio, which the worker records even when
     * alignment fails. Either beats the word-rate estimate.
     */
    private Map<String, MeasuredSpeech> renderedSpeech(com.stemotion.domain.production.entity.Clip activeClip) {
        Map<String, MeasuredSpeech> measured = new java.util.HashMap<>();
        JsonNode sync = currentCaptionSync(activeClip);
        if (sync == null) return measured;
        for (JsonNode scene : sync.path("scenes")) {
            String sceneId = scene.path("sceneId").asText(null);
            if (sceneId == null) continue;
            double sceneSec = scene.path("sceneSec").asDouble();
            if ("ALIGNED".equals(scene.path("status").asText()) && scene.path("lastWordEnd").isNumber()) {
                measured.put(sceneId, new MeasuredSpeech(scene.path("lastWordEnd").asDouble(), sceneSec, false));
            } else if (scene.path("sceneSec").isNumber()
                    && scene.path("audioSec").isNumber() && scene.path("audioSec").asDouble() > 0) {
                measured.put(sceneId, new MeasuredSpeech(scene.path("audioSec").asDouble(), sceneSec, true));
            }
        }
        return measured;
    }

    /** The captionSync summary of the project's current Clip, or null. */
    private JsonNode currentCaptionSync(com.stemotion.domain.production.entity.Clip activeClip) {
        if (activeClip == null) return null;
        try {
            String report = activeClip.getQaReport();
            if (report == null || report.isBlank()) return null;
            JsonNode sync = objectMapper.readTree(report).path("captionSync");
            return sync.isMissingNode() || sync.isNull() ? null : sync;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static final Map<String, String> ON_SCREEN_PROP_LABELS = Map.of(
        "subtitle", "Phụ đề / mô tả phụ",
        "diagramTitle", "Tiêu đề sơ đồ",
        "question", "Câu hỏi",
        "equation", "Công thức",
        "conclusion", "Kết luận",
        "processTitle", "Tiêu đề quy trình",
        "theoremName", "Tên định lý",
        "explanation", "Giải thích"
    );

    private static String colorPropLabel(String key) {
        return switch (key) {
            case "accentColor" -> "nhấn";
            case "backgroundColor" -> "nền";
            case "textColor" -> "chữ";
            case "primaryColor" -> "chính";
            case "secondaryColor" -> "phụ";
            default -> "hiển thị";
        };
    }

    private void checkTextOverflow(Scene scene, SceneResponse dto, List<QaFinding> findings) {
        if (scene.getTitle() != null && scene.getTitle().length() > MAX_TITLE_CHARS) {
            findings.add(new QaFinding(
                QaCheck.ON_SCREEN_TEXT_OVERFLOW, QaSeverity.FAIL, scene.getId(),
                "Tiêu đề phân cảnh dài %d ký tự, sẽ tràn khung hình."
                    .formatted(scene.getTitle().length()),
                "Rút xuống dưới %d ký tự.".formatted(MAX_TITLE_CHARS)
            ));
        }

        // Props that the templates paint directly onto the frame.
        for (String key : List.of("subtitle", "diagramTitle", "question", "equation",
                                  "conclusion", "processTitle", "theoremName", "explanation")) {
            Object value = dto.getFlattenedProps().get(key);
            if (value instanceof String text && text.length() > MAX_ON_SCREEN_TEXT_CHARS) {
                findings.add(new QaFinding(
                    QaCheck.ON_SCREEN_TEXT_OVERFLOW, QaSeverity.WARN, scene.getId(),
                    "Nội dung \"%s\" dài %d ký tự, có thể tràn khung."
                        .formatted(ON_SCREEN_PROP_LABELS.getOrDefault(key, key), text.length()),
                    "Rút xuống dưới %d ký tự.".formatted(MAX_ON_SCREEN_TEXT_CHARS)
                ));
            }
        }
    }

    /**
     * Checks any colour prop against a white frame. Templates render text on a
     * light background, so a pale accent colour leaves the text unreadable on a
     * projector.
     */
    private void checkContrast(Scene scene, SceneResponse dto, List<QaFinding> findings) {
        for (Map.Entry<String, Object> entry : dto.getFlattenedProps().entrySet()) {
            if (!entry.getKey().toLowerCase().contains("color")) {
                continue;
            }
            if (!(entry.getValue() instanceof String hex) || !hex.matches("#[0-9a-fA-F]{6}")) {
                continue;
            }

            double ratio = contrastAgainstWhite(hex);
            if (ratio < MIN_CONTRAST_RATIO) {
                findings.add(new QaFinding(
                    QaCheck.CONTRAST_READABILITY, QaSeverity.WARN, scene.getId(),
                    "Màu %s (%s) có độ tương phản %.1f:1 trên nền sáng."
                        .formatted(colorPropLabel(entry.getKey()), hex, ratio),
                    "Dùng màu đậm hơn để đạt tối thiểu %.1f:1.".formatted(MIN_CONTRAST_RATIO)
                ));
            }
        }
    }

    private void checkRenderFreshness(
            ClipProject project, com.stemotion.domain.script.entity.ScriptVersion version, List<QaFinding> findings) {
        if (project.getVideoUrl() == null) {
            findings.add(new QaFinding(
                QaCheck.RENDER_FRESHNESS, QaSeverity.FAIL, null,
                "Dự án chưa có video đã kết xuất.",
                "Kết xuất video trước khi xuất bản."
            ));
        } else if (isRenderedClipStaleForRevision(project, version)) {
            findings.add(new QaFinding(
                QaCheck.RENDER_FRESHNESS, QaSeverity.FAIL, null,
                "Video MP4 hiện tại là của bản dựng cũ trước khi chỉnh sửa.",
                "Kết xuất lại MP4 mới trước khi xuất bản."
            ));
        }
    }

    // ------------------------------------------------------------- colour math

    /** WCAG contrast ratio of a hex colour against white. */
    private double contrastAgainstWhite(String hex) {
        double r = channel(Integer.parseInt(hex.substring(1, 3), 16));
        double g = channel(Integer.parseInt(hex.substring(3, 5), 16));
        double b = channel(Integer.parseInt(hex.substring(5, 7), 16));
        double luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        return (1.0 + 0.05) / (luminance + 0.05);
    }

    /** sRGB channel to linear light, per the WCAG definition. */
    private double channel(int value) {
        double c = value / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
