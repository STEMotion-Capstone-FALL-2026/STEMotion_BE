package com.stemotion.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stemotion.domain.production.repository.CompositionRepository;
import com.stemotion.domain.production.service.CompositionService;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.script.service.ScriptService;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the producer's "sync durations" leaves behind, without the render worker: captionWords
 * for every narrated scene, saved as the next composition revision through the same
 * {@link CompositionService#applyMeasured} the real sync uses. The words are the narration's,
 * as forced alignment returns them, spread evenly over the scene.
 */
public final class NarrationSyncFixture {

    private NarrationSyncFixture() {}

    public static void sync(ApplicationContext context, String projectId, String producerId) {
        new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).executeWithoutResult(s -> {
            var project = context.getBean(ClipProjectRepository.class).findById(projectId).orElseThrow();
            var version = context.getBean(ScriptService.class).currentVersion(project);
            var compositions = context.getBean(CompositionService.class);
            var composition = compositions.ensure(project, version, producerId);
            int fps = project.getFps() == null || project.getFps() <= 0 ? 30 : project.getFps();
            Map<String, Object> captions = new HashMap<>();
            for (Map<String, Object> scene : compositions.renderInput(version).scenes()) {
                List<Map<String, Object>> words = captionWords(scene, fps);
                if (!words.isEmpty()) captions.put(String.valueOf(scene.get("id")), words);
            }
            compositions.applyMeasured(projectId, version.getId(), composition.getRevision(), Map.of(), captions, producerId);
        });
    }

    /**
     * The same captions written into the composition that will be submitted, without a new
     * revision or a measurement record. For tests that pin composition revisions and STEM
     * snapshot counts of the review itself; they are not about the narration sync.
     */
    public static void captionsInPlace(ApplicationContext context, String projectId, String producerId) {
        new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).executeWithoutResult(s -> {
            var project = context.getBean(ClipProjectRepository.class).findById(projectId).orElseThrow();
            var version = context.getBean(ScriptService.class).currentVersion(project);
            var compositions = context.getBean(CompositionService.class);
            var composition = compositions.ensure(project, version, producerId);
            int fps = project.getFps() == null || project.getFps() <= 0 ? 30 : project.getFps();
            List<Map<String, Object>> scenes = compositions.renderInput(version).scenes();
            for (Map<String, Object> scene : scenes) {
                List<Map<String, Object>> words = captionWords(scene, fps);
                if (!words.isEmpty()) scene.put("captionWords", words);
            }
            try {
                composition.setScenes(context.getBean(ObjectMapper.class).writeValueAsString(scenes));
            } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
                throw new IllegalStateException(ex);
            }
            context.getBean(CompositionRepository.class).saveAndFlush(composition);
        });
    }

    static List<Map<String, Object>> captionWords(Map<String, Object> scene, int fps) {
        String narration = scene.get("narration") instanceof String text ? text.strip() : "";
        if (narration.isEmpty()) return List.of();
        String[] parts = narration.split("\\s+");
        double seconds = ((Number) scene.get("durationInFrames")).doubleValue() / fps;
        double step = seconds / parts.length;
        List<Map<String, Object>> words = new ArrayList<>();
        for (int i = 0; i < parts.length; i++) {
            Map<String, Object> word = new LinkedHashMap<>();
            word.put("text", parts[i]);
            word.put("start", Math.round(i * step * 1000) / 1000.0);
            word.put("end", Math.round((i + 1) * step * 1000) / 1000.0);
            words.add(word);
        }
        return words;
    }
}
