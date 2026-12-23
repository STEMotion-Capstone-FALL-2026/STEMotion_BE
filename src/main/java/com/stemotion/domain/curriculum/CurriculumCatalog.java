package com.stemotion.domain.curriculum;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stemotion.core.enums.StemEnums.StemSubject;
import com.stemotion.core.exception.ApiException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The learning requirements of the 2018 programme for the subjects STEMotion covers. They are a fixed,
 * published text, so they ship with the application and are only read; a project stores the code of the
 * one it teaches, which is what decides the project's grade and subject.
 */
@Component
public class CurriculumCatalog {
    static final String RESOURCE = "curriculum/gdpt2018.v1.json";
    /** More than any one piece of knowledge has ("hình học" has 330), so no grade that teaches it is left out. */
    static final int MAX_RESULTS = 350;
    /** Words that do not say what is being taught. */
    private static final Set<String> FILLER = Set.of("của", "và", "là", "về", "cho", "trong", "các", "những", "một",
        "số", "bài", "học", "dạy", "được", "với", "ở", "có", "thế", "nào", "gì", "vì", "sao", "như", "lớp");

    private record Entry(CurriculumOutcome outcome, String text, String topic, String all, String textPlain, String allPlain) {}

    private final Map<String, Entry> byCode = new LinkedHashMap<>();

    public CurriculumCatalog(ObjectMapper json) {
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            JsonNode root = json.readTree(in);
            String document = root.path("document").asText();
            Map<String, JsonNode> programmes = new LinkedHashMap<>();
            root.path("programmes").forEach(p -> programmes.put(p.path("key").asText(), p));
            for (JsonNode n : root.path("outcomes")) {
                JsonNode programme = programmes.get(n.path("programme").asText());
                String name = programme.path("name").asText();
                int page = n.path("page").asInt();
                add(new CurriculumOutcome(n.path("code").asText(), name,
                    StemSubject.valueOf(programme.path("subject").asText()), n.path("grade").asInt(), page,
                    n.path("section").asText(), n.path("topic").asText(), n.path("text").asText(),
                    document + ", chương trình môn " + name + ", trang " + page));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + RESOURCE, e);
        }
    }

    private void add(CurriculumOutcome o) {
        String text = CurriculumText.words(o.text());
        String topic = CurriculumText.words(o.topic() + " " + o.section());
        String all = text + topic;
        if (byCode.put(o.code(), new Entry(o, text, topic, all, CurriculumText.withoutMarks(text), CurriculumText.withoutMarks(all))) != null) {
            throw new IllegalStateException("Duplicate curriculum code " + o.code());
        }
    }

    public Optional<CurriculumOutcome> find(String code) {
        return code == null ? Optional.empty() : Optional.ofNullable(byCode.get(code)).map(Entry::outcome);
    }

    /** The requirement a new project teaches; without one there is no project. */
    public CurriculumOutcome require(String code) {
        if (code == null || code.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CURRICULUM_REQUIRED",
                "Choose the curriculum requirement (yêu cầu cần đạt) this project teaches", Map.of("field", "curriculumCode"));
        }
        return find(code).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "CURRICULUM_UNKNOWN",
            "This curriculum requirement is not in the 2018 programme: " + code, Map.of("field", "curriculumCode")));
    }

    public record SearchResult(int total, List<CurriculumOutcome> outcomes) {}

    /**
     * Requirements about a piece of knowledge: first those whose own text has the phrase, then those listed
     * under a topic that has it, then those that have every word of it. Nothing looser: a product name such
     * as "bình giữ nhiệt mini" must find nothing rather than something that only shares a word with it.
     */
    public SearchResult search(String query) {
        String phrase = CurriculumText.words(query);
        if (phrase.isBlank()) return new SearchResult(0, List.of());
        boolean unmarked = phrase.equals(CurriculumText.withoutMarks(phrase));
        String printed = CurriculumText.withPrintedNames(phrase, unmarked);
        List<String> words = List.of(printed.trim().split(" ")).stream().filter(w -> !FILLER.contains(w)).distinct().toList();

        List<CurriculumOutcome> inText = new ArrayList<>(), inTopic = new ArrayList<>(), byWords = new ArrayList<>();
        for (Entry e : byCode.values()) {
            String text = unmarked ? e.textPlain() : e.text(), all = unmarked ? e.allPlain() : e.all();
            if (text.contains(phrase) || text.contains(printed)) inText.add(e.outcome());
            else if (all.contains(phrase) || all.contains(printed)) inTopic.add(e.outcome());
            else if (words.size() > 1 && words.stream().allMatch(w -> all.contains(" " + w + " "))) byWords.add(e.outcome());
        }
        List<CurriculumOutcome> found = new ArrayList<>(inText);
        found.addAll(inTopic);
        // Scattered words are a guess; they only help when the phrase itself is nowhere.
        if (found.isEmpty()) found.addAll(byWords);
        return new SearchResult(found.size(), List.copyOf(found.subList(0, Math.min(MAX_RESULTS, found.size()))));
    }
}
