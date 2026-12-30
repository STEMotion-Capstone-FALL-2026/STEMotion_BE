package com.stemotion.domain.script.workbook;

import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.curriculum.CurriculumCatalog;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.script.dto.SceneDtos.SceneRequest;
import com.stemotion.domain.script.dto.ScriptDtos.SceneChange;
import com.stemotion.domain.script.dto.ScriptDtos.UpdateScriptRequest;
import com.stemotion.domain.script.entity.Scene;
import com.stemotion.domain.script.entity.ScriptVersion;
import com.stemotion.domain.script.mapper.SceneMapper;
import com.stemotion.domain.script.repository.SceneRepository;
import com.stemotion.domain.script.service.ScriptService;
import com.stemotion.domain.script.workbook.WorkbookDtos.BriefChange;
import com.stemotion.domain.script.workbook.WorkbookDtos.ImportResult;
import com.stemotion.domain.stem.StemDtos;
import com.stemotion.domain.stem.StemDtos.Brief;
import com.stemotion.domain.stem.StemDtos.Finding;
import com.stemotion.domain.stem.StemService;
import jakarta.persistence.EntityManager;
import org.dhatim.fastexcel.Workbook;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * A script and its STEM brief as one Excel file: download it filled in with what the project has, edit it
 * at a desk or away from the network, upload it, look at what would change, then apply.
 */
@Service
public class ScriptWorkbookService {

    private static final String STAMP = "STEMOTION-1";

    private final ScriptService scripts;
    private final SceneRepository scenes;
    private final SceneMapper mapper;
    private final CurriculumCatalog curriculum;
    private final StemService stem;
    private final EntityManager em;
    private final TransactionTemplate transaction;

    public ScriptWorkbookService(ScriptService scripts, SceneRepository scenes, SceneMapper mapper, CurriculumCatalog curriculum,
                                 ObjectProvider<StemService> stem, EntityManager em, PlatformTransactionManager transactions) {
        this.scripts = scripts;
        this.scenes = scenes;
        this.mapper = mapper;
        this.curriculum = curriculum;
        this.stem = stem.getIfAvailable();
        this.em = em;
        this.transaction = new TransactionTemplate(transactions);
    }

    public byte[] template(String projectId, String actor) {
        return transaction.execute(status -> {
            ClipProject project = scripts.getOrThrow(projectId);
            ScriptVersion version = scripts.currentVersion(project);
            List<SceneSheet.Current> current = current(version);
            var out = new ByteArrayOutputStream();
            try (var workbook = new Workbook(out, "STEMotion", "1.0")) {
                workbook.setGlobalDefaultFont("Arial", 11);
                String lesson = lesson(project);
                SceneSheet.write(workbook.newWorksheet(SceneSheet.NAME), project.getTitle(), lesson,
                    String.join("|", STAMP, projectId, version.getId(), String.valueOf(revision(version))), current, fps(project));
                if (stem != null) {
                    Brief brief = stem.get(projectId, version.getId(), actor).brief();
                    Map<String, String> numbers = new HashMap<>();
                    for (int i = 0; i < current.size(); i++) numbers.put(current.get(i).scene().getId(), String.valueOf(i + 1));
                    BriefSheet.write(workbook.newWorksheet(BriefSheet.NAME), project.getTitle(), lesson,
                        brief == null ? BriefSheet.empty() : brief, numbers);
                }
            } catch (IOException impossible) {
                throw new IllegalStateException(impossible);
            }
            return out.toByteArray();
        });
    }

    /** Runs the import and undoes it, so every rule of a real save has been asked. */
    public ImportResult preview(String projectId, MultipartFile upload, String actor) {
        WorkbookFile file = read(upload);
        return transaction.execute(status -> {
            ImportResult result = run(projectId, file, actor, null, null);
            status.setRollbackOnly();
            return result;
        });
    }

    /** @param scriptRevision the revisions the preview was computed against; anything newer is a conflict */
    public ImportResult apply(String projectId, MultipartFile upload, String actor, int scriptRevision, Integer briefRevision) {
        WorkbookFile file = read(upload);
        return transaction.execute(status -> {
            ImportResult result = run(projectId, file, actor, scriptRevision, briefRevision);
            if (!result.errors().isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "WORKBOOK_INVALID", "Tệp Excel còn lỗi nên chưa ghi gì vào dự án.",
                    Map.of("errors", result.errors()));
            }
            return result;
        });
    }

    private static WorkbookFile read(MultipartFile upload) {
        return WorkbookFile.read(upload, Map.of(SceneSheet.NAME, SceneSheet.COLUMNS, BriefSheet.NAME, BriefSheet.COLUMNS));
    }

    private ImportResult run(String projectId, WorkbookFile file, String actor, Integer scriptRevision, Integer briefRevision) {
        boolean applying = scriptRevision != null;
        // Locked first, so nobody saves the draft between the comparison and the write.
        ClipProject project = scripts.lockOrThrow(projectId);
        ScriptVersion version = scripts.currentVersion(project);
        int revision = revision(version);
        if (applying && scriptRevision != revision) throw ApiException.staleRevision("SCRIPT_DRAFT", revision, scriptRevision, "Script draft changed; preview again");

        List<String> errors = new ArrayList<>(), warnings = new ArrayList<>();
        var sceneSheet = file.sheet(SceneSheet.NAME);
        String[] stamp = sceneSheet == null ? new String[0] : sceneSheet.lines().stream().map(line -> line.at(SceneSheet.COLUMNS - 1))
            .filter(text -> text.startsWith(STAMP + "|")).findFirst().orElse("").split("\\|");
        if (stamp.length != 4) {
            errors.add("Đây không phải file mẫu của STEMotion. Hãy tải file mẫu từ dự án này rồi điền vào đó.");
        } else if (!stamp[1].equals(projectId)) {
            errors.add("File mẫu này được tải từ một dự án khác. Hãy tải file mẫu từ dự án này.");
        }
        if (!errors.isEmpty()) return failed(errors, warnings, revision);
        if (!stamp[2].equals(version.getId()) || !stamp[3].equals(String.valueOf(revision))) {
            warnings.add("Kịch bản trên web đã được sửa sau khi tải file mẫu. Nội dung trong tệp sẽ thay cho nội dung hiện tại; hãy xem kỹ các thay đổi bên dưới.");
        }

        // ---- read both sheets completely, so every mistake is listed at once
        List<Scene> before = copy(scripts.scenesOf(version));
        List<SceneSheet.Current> current = current(version);
        var lesson = new SceneContent.Lesson(project.getSubject() == null ? "" : project.getSubject().name(),
            Objects.toString(project.getGradeLevel(), ""), project.getOwner().getFullName());
        SceneSheet.Parsed parsedScenes = SceneSheet.read(sceneSheet.lines(), current, fps(project), lesson, errors, warnings);
        errors = WorkbookFile.merge(sceneSheet.problems(), errors);
        for (SceneSheet.Current scene : current) {
            if (!parsedScenes.keptLineages().contains(scene.lineage()) && !parsedScenes.rows().isEmpty() && scenes.hasFeedback(scene.scene().getId())) {
                errors.add(SceneSheet.NAME + ": cảnh “" + scene.scene().getTitle() + "” có góp ý của người duyệt nên không bỏ được. Hãy giữ dòng đó trong tệp.");
            }
        }
        var briefSheet = stem == null ? null : file.sheet(BriefSheet.NAME);
        StemDtos.View view = stem == null ? null : stem.get(projectId, version.getId(), actor);
        Brief oldBrief = view == null ? null : view.brief();
        Brief seedBrief = oldBrief != null ? oldBrief : defaultBriefForProject(project);
        Integer oldBriefRevision = oldBrief == null ? null : Integer.valueOf(view.revision());
        BriefSheet.Parsed parsedBrief = null;
        if (briefSheet != null) {
            List<String> found = new ArrayList<>();
            var numbers = new LinkedHashSet<>(parsedScenes.rows().stream().map(SceneSheet.Row::number).filter(n -> !n.isEmpty()).toList());
            parsedBrief = BriefSheet.read(briefSheet.lines(), seedBrief, view.evidence(), numbers, found);
            errors.addAll(WorkbookFile.merge(briefSheet.problems(), found));
        }
        if (!errors.isEmpty()) return failed(errors, warnings, revision);

        // ---- write
        List<SceneRequest> wanted = parsedScenes.rows().stream().map(SceneSheet.Row::request).toList();
        boolean sameScenes = parsedScenes.rows().stream().noneMatch(SceneSheet.Row::changed)
            && wanted.stream().map(SceneRequest::getId).toList().equals(before.stream().map(Scene::getId).toList());
        Integer seconds = project.getTotalDurationSeconds();
        if (!sameScenes) {
            seconds = scripts.updateDraft(projectId, new UpdateScriptRequest(null, null, null, null, null, wanted, revision)).totalDurationSeconds();
            // The STEM service reads the version again from the database.
            em.flush();
        }
        List<Scene> after = scripts.scenesOf(version);
        Map<String, String> idByNumber = new LinkedHashMap<>(), placeById = new LinkedHashMap<>();
        for (int i = 0; i < after.size(); i++) {
            idByNumber.put(parsedScenes.rows().get(i).number(), after.get(i).getId());
            placeById.put(after.get(i).getId(), String.valueOf(i + 1));
        }
        List<BriefChange> briefChanges = List.of();
        if (parsedBrief != null && parsedBrief.filled()) {
            Brief brief = parsedBrief.brief(seedBrief, idByNumber);
            if (!brief.equals(oldBrief)) {
                if (applying && !Objects.equals(briefRevision, oldBriefRevision)) {
                    throw ApiException.staleRevision("STEM_BRIEF", oldBriefRevision, briefRevision, "STEM brief changed; preview again");
                }
                briefChanges = BriefSheet.changes(oldBrief, brief, placeById);
                int draft = revision(version);
                StemDtos.View base = oldBrief != null ? view
                    : stem.create(projectId, version.getId(), actor, new StemDtos.Create("stem.v1", draft, "excel-" + UUID.randomUUID()));
                view = stem.save(projectId, version.getId(), actor,
                    new StemDtos.Save("stem.v1", base.revision(), draft, "excel-" + UUID.randomUUID(), brief, view.evidence()));
            }
        }
        if (view != null && briefChanges.isEmpty()) view = stem.get(projectId, version.getId(), actor);
        List<SceneChange> sceneChanges = sameScenes ? List.of() : scripts.sceneChanges(before, after);
        return new ImportResult(applying, List.of(), warnings, after.size(), seconds, sceneChanges, briefChanges, missing(view),
            // A preview answers the revisions from before its trial run: the ones to send back when applying.
            applying ? revision(version) : revision,
            !applying ? oldBriefRevision : view == null || view.brief() == null ? null : Integer.valueOf(view.revision()));
    }

    private static List<Finding> missing(StemDtos.View view) {
        if (view == null || "OFF".equals(view.effectiveMode())) return List.of();
        if (view.brief() == null) return List.of(new Finding("TECH-BRIEF", "brief", "ERROR", "STEM brief is missing"));
        return view.findings().stream().filter(finding -> "ERROR".equals(finding.severity())).toList();
    }

    private static ImportResult failed(List<String> errors, List<String> warnings, int revision) {
        return new ImportResult(false, errors, warnings, 0, null, List.of(), List.of(), List.of(), revision, null);
    }

    private List<SceneSheet.Current> current(ScriptVersion version) {
        return scripts.scenesOf(version).stream().map(scene -> new SceneSheet.Current(scene.lineage(), mapper.toResponse(scene))).toList();
    }

    /** The import changes the loaded scenes in place, so the ones to compare with are copied first. */
    private static List<Scene> copy(List<Scene> scenes) {
        return scenes.stream().map(scene -> {
            Scene copy = Scene.builder().orderNo(scene.getOrderNo()).sceneType(scene.getSceneType()).title(scene.getTitle())
                .narration(scene.getNarration()).durationInFrames(scene.getDurationInFrames()).props(scene.getProps()).lineageId(scene.lineage()).build();
            copy.setId(scene.getId());
            return copy;
        }).toList();
    }

    private static int revision(ScriptVersion version) {
        return version.getDraftRevision() == null ? 0 : version.getDraftRevision();
    }

    private static int fps(ClipProject project) {
        return project.getFps() == null || project.getFps() <= 0 ? 30 : project.getFps();
    }

    private String lesson(ClipProject project) {
        return curriculum.find(project.getCurriculumCode())
            .map(o -> o.programme() + " · " + o.gradeLevel() + " · Yêu cầu cần đạt: " + o.text() + " (" + o.citation() + ")")
            .orElseGet(() -> Objects.toString(project.getGradeLevel(), "") + " · Dự án chưa chọn yêu cầu cần đạt");
    }

    /**
     * When a legacy project without a curriculumCode imports an Excel STEM brief before opening the web brief,
     * pre-populate gradeKey and CT GDPT 2018-aligned anchor subjectKey from the project's grade and subject.
     */
    private static Brief defaultBriefForProject(ClipProject project) {
        Brief empty = BriefSheet.empty();
        if (project.getCurriculumCode() != null && !project.getCurriculumCode().isBlank()) return empty;
        var matcher = java.util.regex.Pattern.compile("\\d{1,2}").matcher(Objects.toString(project.getGradeLevel(), ""));
        Integer grade = null;
        if (matcher.find()) {
            int parsed = Integer.parseInt(matcher.group());
            if (parsed >= 1 && parsed <= 12) grade = parsed;
        }
        String gradeKey = grade == null ? null : "GRADE_" + grade;
        List<String> subjectKeys = List.of();
        if (project.getSubject() != null) {
            String raw = project.getSubject().name();
            String mapped = raw;
            if (grade != null && grade <= 5 && List.of("Physics", "Chemistry", "Biology").contains(raw)) {
                mapped = "Science";
            } else if (grade != null && grade >= 6 && grade <= 9 && List.of("Chemistry", "Biology").contains(raw)) {
                mapped = "Physics";
            }
            subjectKeys = List.of(mapped);
        }
        return new Brief(empty.policyVersionId(), empty.topicVersionId(), gradeKey, subjectKeys, empty.outcomeIds(),
            empty.scopeOfClip(), empty.context(), empty.distributionChannels(), empty.objectives(), empty.studentTasks(),
            empty.contributions(), empty.safetyNotes(), empty.rawLegacy(), empty.steps());
    }
}
