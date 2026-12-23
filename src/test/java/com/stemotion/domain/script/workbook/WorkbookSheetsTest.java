package com.stemotion.domain.script.workbook;

import com.stemotion.core.enums.StemEnums.SceneType;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.script.dto.SceneDtos.SceneResponse;
import com.stemotion.domain.script.mapper.ScenePropsValidator;
import com.stemotion.domain.stem.StemDtos.Brief;
import com.stemotion.domain.stem.StemDtos.ContextEntry;
import com.stemotion.domain.stem.StemDtos.Contribution;
import com.stemotion.domain.stem.StemDtos.Evidence;
import com.stemotion.domain.stem.StemDtos.LessonStep;
import com.stemotion.domain.stem.StemDtos.Objective;
import com.stemotion.domain.stem.StemDtos.Task;
import com.stemotion.domain.stem.StemDtos.UsageContext;
import org.dhatim.fastexcel.Workbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Both sheets written, read back and edited the way a teacher would, without a database. */
class WorkbookSheetsTest {

    private static final String SCENES = SceneSheet.NAME, BRIEF = BriefSheet.NAME;
    private static final SceneContent.Lesson LESSON = new SceneContent.Lesson("Physics", "Lớp 8", "Cô Lan");

    private static Map<String, Object> props(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }

    /** One scene of every kind, with the extras a producer or the studio may have added. */
    private static final List<SceneSheet.Current> ALL = List.of(
        scene("a", SceneType.TITLE_HERO, props("subtitle", "Vì sao đi trên băng dễ trượt?", "subject", "Physics", "gradeLevel", "Lớp 8", "badgeText", "STEM", "extra", 1)),
        scene("b", SceneType.ILLUSTRATED_EXPLAINER, props("headline", "Ma sát cản chuyển động", "caption", "Lốp xe", "ambience", "lab", "layout", "exchange",
            "icons", List.of(props("name", "car", "label", "Ô tô", "at", "xe"), props("name", "gauge", "label", "Lực kế")))),
        scene("c", SceneType.MATH_FORMULA, props("latex", "|F| = \\mu N", "steps", List.of(props("label", "Áp lực", "latexSnippet", "|N| = mg", "explanation", "Mặt phẳng ngang"),
            props("label", "Kết quả", "latexSnippet", "", "explanation", "Tỉ lệ thuận")))),
        scene("d", SceneType.CHEMICAL_REACTION, props("equation", "Fe + 2HCl", "reactants", "Sắt", "products", "FeCl2", "condition", "", "observation", "Sủi bọt", "flaskColor", "#0ea5e9")),
        scene("e", SceneType.PROCESS_TIMELINE, props("processTitle", "Vòng tuần hoàn", "stages", List.of(props("stageNumber", 1, "title", "Bay hơi", "description", "Nước nóng lên", "badge", "Pha 1"),
            props("stageNumber", 2, "title", "Ngưng tụ", "description", "", "badge", "Pha 2")))),
        scene("f", SceneType.DATA_CHART, props("chartType", "line", "xAxisLabel", "Thời gian", "yAxisLabel", "Vận tốc", "dataPoints", List.of(props("label", "1s", "value", 3.5), props("label", "2s", "value", 7)))),
        scene("g", SceneType.COMPARISON_SPLIT, props("topicA", props("title", "Trượt", "badge", "A", "points", List.of("Lực lớn", "Nóng"), "color", "#111111"),
            "topicB", props("title", "Lăn", "badge", "B", "points", List.of("Lực nhỏ"), "color", "#222222"), "conclusion", "Lăn dễ hơn trượt")),
        scene("h", SceneType.STEM_QUIZ, props("question", "Lực nào cản?", "options", List.of("Ma sát", "Trọng lực"), "correctIndex", 0, "hint", "Nhìn lốp xe", "explanation", "Vì ngược chiều")),
        scene("i", SceneType.OUTRO, props("summaryPoints", List.of("Ma sát trượt", "Ma sát lăn"), "nextLessonSuggestion", "Áp suất", "instructorName", "Thầy Nam")),
        scene("j", SceneType.GEOMETRY_SPACE, props("shapeType", "cone_3d", "theoremName", "Nón", "formulaLatex", "V", "dimensions", props("a", 1, "b", 2, "c", 3), "explanation", "x")));

    private static SceneSheet.Current scene(String id, SceneType type, Map<String, Object> props) {
        return new SceneSheet.Current("line-" + id, new SceneResponse(id, type, "Cảnh " + id, "Lời thoại của cảnh " + id, 134, props));
    }

    private static final Brief STEM = new Brief("policy", null, "GRADE_8", List.of("Physics"), List.of("yccd"), "Mô hình ma sát", new UsageContext(
        new ContextEntry("IN_CLASS_SCREEN", "cũ", null), List.of(new ContextEntry("GROUP_PRACTICE", "Có lực kế", "Chia nhóm 4"))), List.of("DEPARTMENT_LIBRARY"),
        List.of(new Objective("OBJ1", "yccd", "Đo lực ma sát", "Đọc đúng lực kế"), new Objective("o-2", "yccd", "So sánh", null)),
        List.of(new Task("Task 1", "Kéo khối gỗ", "Làm mẫu", "Khối gỗ, lực kế", "Không đùa nghịch", "Bảng số liệu", "GROUP_PRACTICE")),
        List.of(new Contribution("S", "Ma sát", List.of("OBJ1"), List.of("Task 1"))), "Đeo găng", null,
        List.of(new LessonStep("OPENING_PROBLEM", List.of("a", "b"), null, List.of("OBJ1")), new LessonStep("BACKGROUND_KNOWLEDGE", List.of(), "", List.of()),
            new LessonStep("CLOSING_SHARE_REFLECT", List.of("i"), "Task 1", List.of())));

    private static Grid template(Brief brief) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var workbook = new Workbook(out, "test", "1.0")) {
            SceneSheet.write(workbook.newWorksheet(SCENES), "Lực ma sát", "KHTN · Lớp 8", "STEMOTION-1|p|v|3", ALL, 30);
            Map<String, String> numbers = new LinkedHashMap<>();
            for (int i = 0; i < ALL.size(); i++) numbers.put(ALL.get(i).scene().getId(), String.valueOf(i + 1));
            BriefSheet.write(workbook.newWorksheet(BRIEF), "Lực ma sát", "KHTN · Lớp 8", brief, numbers);
        }
        return Grid.of(out.toByteArray());
    }

    private final List<String> errors = new ArrayList<>(), warnings = new ArrayList<>();

    private static WorkbookFile open(byte[] bytes) {
        return WorkbookFile.read(new MockMultipartFile("file", "kich ban.xlsx", null, bytes), Map.of(SCENES, SceneSheet.COLUMNS, BRIEF, BriefSheet.COLUMNS));
    }

    private SceneSheet.Parsed scenes(Grid grid) throws Exception {
        var sheet = open(grid.bytes()).sheet(SCENES);
        errors.addAll(sheet.problems());
        return SceneSheet.read(sheet.lines(), ALL, 30, LESSON, errors, warnings);
    }

    private BriefSheet.Parsed brief(Grid grid, Brief old, List<Evidence> evidence) throws Exception {
        var sheet = open(grid.bytes()).sheet(BRIEF);
        errors.addAll(sheet.problems());
        return BriefSheet.read(sheet.lines(), old, evidence, Set.of("1", "2", "9"), errors);
    }

    @Test
    void anUntouchedFileChangesNothing() throws Exception {
        var parsed = scenes(template(STEM));
        assertThat(errors).isEmpty();
        assertThat(warnings).isEmpty();
        assertThat(parsed.rows()).hasSize(ALL.size()).noneMatch(SceneSheet.Row::changed);
        for (int i = 0; i < ALL.size(); i++) {
            var row = parsed.rows().get(i).request();
            var stored = ALL.get(i).scene();
            assertThat(row.getId()).isEqualTo(stored.getId());
            assertThat(row.getProps()).as(stored.getType().name()).isEqualTo(stored.getFlattenedProps());
            assertThat(row.getDurationInFrames()).as("4,47 giây shown as 4,5 keeps the exact frames").isEqualTo(134);
        }
        var stem = brief(template(STEM), STEM, List.of());
        assertThat(errors).isEmpty();
        assertThat(stem.brief(STEM, Map.of("1", "a", "2", "b", "9", "i"))).isEqualTo(STEM);
    }

    @Test
    void theNumbersOfNewRowsCanBeUsedByTheStemSheet() throws Exception {
        assertThat(template(STEM).get(SCENES, 5, 'A')).isEqualTo("1");
        assertThat(template(STEM).get(SCENES, 15, 'A')).isEqualTo("11");
        assertThat(template(STEM).get(SCENES, 15, 'B')).isEmpty();
    }

    @Test
    void editsAddsMovesAndRemovesScenes() throws Exception {
        var grid = template(STEM)
            .set(SCENES, 5, 'D', "Lời mới hoàn toàn khác cho cảnh mở đầu")
            .clear(SCENES, 8)
            .swap(SCENES, 6, 7)
            .set(SCENES, 15, 'B', "biểu đồ số liệu").set(SCENES, 15, 'C', "Lực ma sát theo bề mặt").set(SCENES, 15, 'D', "Bề mặt càng nhám lực ma sát càng lớn")
            .set(SCENES, 15, 'F', "Cột | Bề mặt | Lực (N)").set(SCENES, 15, 'G', "Kính | 0,8\nGỗ | 3.5\nVải | 6");
        var rows = scenes(grid).rows();
        assertThat(errors).isEmpty();
        assertThat(rows.stream().map(r -> r.request().getId()).toList()).isEqualTo(List.of("a", "c", "b", "e", "f", "g", "h", "i", "j", "excel-15"));
        assertThat(rows.get(0).changed()).isTrue();
        assertThat(rows.get(0).request().getProps()).as("what Excel does not show is kept").containsEntry("extra", 1);
        assertThat(rows.get(1).changed()).isFalse();
        var added = rows.get(9).request();
        assertThat(added.getType()).isEqualTo(SceneType.DATA_CHART);
        assertThat(added.getProps()).containsEntry("chartType", "bar").containsEntry("motionVersion", 1);
        assertThat(((List<?>) added.getProps().get("dataPoints")).toString()).contains("label=Kính, value=0.8").contains("value=3.5").contains("value=6");
        assertThat(added.getDurationInFrames()).as("9 words: 5 s estimated").isEqualTo(150);
    }

    @Test
    void theVoiceIsDroppedOnlyWhenItsWordsChange() throws Exception {
        var spoken = List.of(new SceneSheet.Current("line-a", new SceneResponse("a", SceneType.OUTRO, "Kết", "Tạm biệt các em", 150,
            props("summaryPoints", List.of("x"), "nextLessonSuggestion", "", "instructorName", "N", "captionWords", List.of("w"), "narrationAudioUrl", "u"))));
        var out = new ByteArrayOutputStream();
        try (var workbook = new Workbook(out, "test", "1.0")) {
            SceneSheet.write(workbook.newWorksheet(SCENES), "x", "y", "z", spoken, 30);
        }
        for (var words : List.of("Tạm biệt các em", "Hẹn gặp lại các em")) {
            var sheet = open(Grid.of(out.toByteArray()).set(SCENES, 5, 'C', "Tiêu đề mới").set(SCENES, 5, 'D', words).bytes()).sheet(SCENES);
            var props = SceneSheet.read(sheet.lines(), spoken, 30, LESSON, errors, warnings).rows().get(0).request().getProps();
            assertThat(props.containsKey("captionWords")).isEqualTo(words.startsWith("Tạm"));
            assertThat(props.containsKey("narrationAudioUrl")).isEqualTo(words.startsWith("Tạm"));
        }
    }

    @Test
    void aCopiedRowIsANewScene() throws Exception {
        var grid = template(STEM);
        for (char c = 'A'; c <= 'J'; c++) grid.set(SCENES, 15, c, grid.get(SCENES, 14, c));
        grid.set(SCENES, 15, 'A', "").set(SCENES, 15, 'C', "Hình nón thứ hai");
        var rows = scenes(grid).rows();
        assertThat(errors).isEmpty();
        assertThat(rows.get(9).request().getId()).isEqualTo("j");
        assertThat(rows.get(10).request().getId()).isEqualTo("excel-15");
        assertThat(rows.get(10).request().getProps()).containsEntry("shapeType", "cone_3d");
    }

    /** What the reader accepts must also be accepted by the check every saved scene goes through. */
    @Test
    void newScenesOfEveryKindPassTheSceneCheck() throws Exception {
        var grid = template(STEM);
        for (int r = 5; r <= 14; r++) grid.set(SCENES, r, 'J', "");
        grid.clear(SCENES, 14);
        var rows = scenes(grid).rows();
        assertThat(errors).isEmpty();
        assertThat(rows).hasSize(9).allMatch(SceneSheet.Row::changed);
        var validator = new ScenePropsValidator();
        rows.forEach(row -> validator.validate(row.request().getType(), row.request().getProps()));
        assertThat(rows.get(0).request().getProps()).containsEntry("subject", "Physics").containsEntry("gradeLevel", "Lớp 8");
        assertThat(rows.get(8).request().getProps()).containsEntry("instructorName", "Cô Lan");
    }

    @Test
    void everyMistakeIsNamedWithItsRow() throws Exception {
        var grid = template(STEM)
            .set(SCENES, 5, 'D', "").set(SCENES, 6, 'B', "Hoạt hình").set(SCENES, 7, 'C', "").set(SCENES, 8, 'E', "lâu")
            .set(SCENES, 9, 'G', "Bay hơi | Nước nóng lên").set(SCENES, 10, 'G', "1s | nhanh\n2s | 7").set(SCENES, 11, 'I', "")
            .set(SCENES, 12, 'H', "D").set(SCENES, 13, 'A', "1").set(SCENES, 14, 'F', "sửa hình")
            .set(SCENES, 15, 'B', "Sơ đồ Minh họa").set(SCENES, 15, 'C', "x").set(SCENES, 15, 'D', "y")
            .set(SCENES, 16, 'B', "Hoạt họa Khái niệm").set(SCENES, 16, 'C', "x").set(SCENES, 16, 'D', "y").set(SCENES, 16, 'F', "z").set(SCENES, 16, 'G', "Con mèo | mèo")
            .formula(SCENES, 17, 'C', "A1&\"x\"");
        scenes(grid);
        var text = String.join("\n", errors);
        assertThat(text).contains("Phân cảnh, dòng 5: thiếu lời thoại", "Phân cảnh, dòng 6: không có loại cảnh “Hoạt hình”",
            "Phân cảnh, dòng 7: thiếu tiêu đề", "Phân cảnh, dòng 8: thời lượng “lâu”", "Phân cảnh, dòng 9: cần ít nhất 2 giai đoạn",
            "Phân cảnh, dòng 10: số liệu “1s”", "Phân cảnh, dòng 11: thiếu kết luận", "Phân cảnh, dòng 12: đáp án đúng “D”",
            "Phân cảnh, dòng 13: cảnh số 1 bị trùng", "Phân cảnh, dòng 14: loại cảnh “Hình học & Tọa độ” chỉ sửa được",
            "Phân cảnh, dòng 15: loại cảnh “Sơ đồ Minh họa” cần dựng hình", "Phân cảnh, dòng 16: không có hình tên “Con mèo”",
            "Phân cảnh, dòng 17: ô C17 chứa công thức");
    }

    @Test
    void changedColumnsAreRefusedInsteadOfGuessed() throws Exception {
        scenes(template(STEM).set(SCENES, 4, 'D', "Ghi chú"));
        assertThat(errors).containsExactly("Phân cảnh: hàng tiêu đề cột đã bị đổi. Hãy tải lại file mẫu.");
    }

    @Test
    void aBriefIsWrittenFromNothing() throws Exception {
        var empty = BriefSheet.empty();
        assertThat(brief(template(empty), empty, List.of()).filled()).isFalse();
        var grid = template(empty);
        int scope = grid.row(BRIEF, "Phạm vi"), objective = grid.row(BRIEF, "MT1"), task = grid.row(BRIEF, "NV1"), first = grid.row(BRIEF, "1. Mở đầu"), last = grid.row(BRIEF, "6. Chia sẻ");
        grid.set(BRIEF, scope, 'B', "Mô hình").set(BRIEF, scope + 1, 'B', "Đeo găng").set(BRIEF, scope + 2, 'B', "Thực hành nhóm")
            .set(BRIEF, objective, 'B', "Đo lực").set(BRIEF, objective, 'C', "Đọc đúng số")
            .set(BRIEF, task, 'B', "Kéo gỗ").set(BRIEF, grid.row(BRIEF, "Khoa học"), 'B', "Ma sát").set(BRIEF, grid.row(BRIEF, "Khoa học"), 'C', "mt1").set(BRIEF, grid.row(BRIEF, "Khoa học"), 'D', "NV1")
            .set(BRIEF, first, 'B', "1; 2").set(BRIEF, last, 'B', 9).set(BRIEF, last, 'C', "NV1").set(BRIEF, last, 'D', "MT1");
        var parsed = brief(grid, empty, List.of());
        assertThat(errors).isEmpty();
        var made = parsed.brief(empty, Map.of("1", "a", "2", "b", "9", "i"));
        assertThat(made.context().primary().key()).isEqualTo("GROUP_PRACTICE");
        assertThat(made.studentTasks().get(0).executionContextKey()).isEqualTo("GROUP_PRACTICE");
        assertThat(made.contributions()).containsExactly(new Contribution("S", "Ma sát", List.of("OBJ1"), List.of("TASK1")));
        assertThat(made.steps()).containsExactly(new LessonStep("OPENING_PROBLEM", List.of("a", "b"), null, List.of()),
            new LessonStep("CLOSING_SHARE_REFLECT", List.of("i"), "TASK1", List.of("OBJ1")));
        assertThat(BriefSheet.changes(null, made, Map.of("a", "1", "b", "2", "i", "9")).stream().map(c -> c.label() + "=" + c.after()).collect(Collectors.joining("\n")))
            .contains("Mục tiêu MT1=Đo lực\nBiểu hiện: Đọc đúng số").contains("Bước 6. Chia sẻ / Thảo luận / Vận dụng=Cảnh 9\nNhiệm vụ: NV1\nMục tiêu: MT1");
    }

    @Test
    void briefMistakesAreNamedAndEvidenceIsProtected() throws Exception {
        var grid = template(STEM);
        int objective = grid.row(BRIEF, "MT1"), task = grid.row(BRIEF, "NV1"), first = grid.row(BRIEF, "1. Mở đầu");
        grid.set(BRIEF, first, 'B', "1, 25").set(BRIEF, first, 'D', "MT7").set(BRIEF, task, 'G', "Ở nhà").set(BRIEF, objective + 1, 'A', "MT1")
            .set(BRIEF, grid.row(BRIEF, "Bối cảnh"), 'B', "Trên xe buýt");
        brief(grid, STEM, List.of());
        assertThat(errors).contains("Hồ sơ STEM, dòng " + first + ": không có cảnh số “25”", "Hồ sơ STEM, dòng " + first + ": không có mục tiêu “MT7”",
            "Hồ sơ STEM: bối cảnh học tập chính “Trên xe buýt” không có trong danh sách", "Hồ sơ STEM, dòng " + (objective + 1) + ": mã MT1 bị trùng");
        assertThat(String.join("\n", errors)).contains("dòng " + task + ": bối cảnh “Ở nhà”");

        errors.clear();
        var gone = template(STEM);
        gone.clear(BRIEF, gone.row(BRIEF, "MT2"));
        brief(gone, STEM, List.of(new Evidence("e", "a", null, "o-2", "S", "x")));
        assertThat(errors).singleElement().asString().contains("đang được minh chứng STEM dùng");
        errors.clear();
        brief(gone, STEM, List.of(new Evidence("e", "a", null, "OBJ1", "S", "x")));
        assertThat(errors).isEmpty();
    }

    /**
     * The template above, edited and saved by Microsoft Excel 16: a longer opening with a line break, part of
     * a narration in bold, the row of "Phản ứng Hóa học" deleted and a closing scene typed in an empty row.
     */
    @Test
    void aFileSavedByExcelIsRead() throws Exception {
        byte[] saved = getClass().getResourceAsStream("/workbook/saved-by-excel.xlsx").readAllBytes();
        var file = open(saved);
        var rows = SceneSheet.read(file.sheet(SCENES).lines(), ALL, 30, LESSON, errors, warnings).rows();
        assertThat(file.sheet(SCENES).problems()).isEmpty();
        assertThat(errors).isEmpty();
        assertThat(rows.stream().map(r -> r.request().getId()).toList()).isEqualTo(List.of("a", "b", "c", "e", "f", "g", "h", "i", "j", "excel-14"));
        assertThat(rows.stream().filter(SceneSheet.Row::changed).map(SceneSheet.Row::line).toList()).containsExactly(5, 14);
        assertThat(rows.get(0).request().getNarration()).isEqualTo("Vì sao đi trên băng dễ trượt?\nCùng tìm hiểu nhé.");
        assertThat(rows.get(9).request().getDurationInFrames()).isEqualTo(195);
        assertThat(rows.get(9).request().getProps()).containsEntry("summaryPoints", List.of("Ý một", "Ý hai"));

        var stem = BriefSheet.read(file.sheet(BRIEF).lines(), STEM, List.of(), Set.of("1", "2", "9"), errors);
        assertThat(errors).isEmpty();
        assertThat(stem.brief(STEM, Map.of("1", "a", "2", "b", "9", "i"))).isEqualTo(STEM);
    }

    @Test
    void onlyAPlainWorkbookIsOpened() throws Exception {
        byte[] good = template(STEM).bytes();
        record Bad(String name, byte[] bytes, String code) {}
        for (Bad bad : List.of(new Bad("a.xls", good, "WORKBOOK_TYPE"), new Bad("a.xlsm", good, "WORKBOOK_TYPE"),
            new Bad("a.xlsx", "không phải zip".getBytes(), "WORKBOOK_UNREADABLE"), new Bad("a.xlsx", new byte[0], "WORKBOOK_UNREADABLE"),
            new Bad("a.xlsx", new byte[(int) WorkbookFile.MAX_BYTES + 1], "FILE_TOO_LARGE"),
            new Bad("a.xlsx", zip("xl/vbaProject.bin", 10), "WORKBOOK_TYPE"), new Bad("a.xlsx", zip("word/document.xml", 10), "WORKBOOK_UNREADABLE"),
            new Bad("a.xlsx", zip("xl/worksheets/sheet1.xml", 40 * 1024 * 1024), "FILE_TOO_LARGE"))) {
            assertThatThrownBy(() -> WorkbookFile.read(new MockMultipartFile("file", bad.name(), null, bad.bytes()), Map.of(SCENES, 10)))
                .as(bad.name() + " " + bad.code()).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo(bad.code()));
        }
    }

    @Test
    void mistakesAreListedFromTopToBottomAndAFormulaOnlyOnce() {
        assertThat(WorkbookFile.merge(List.of("Phân cảnh, dòng 7: ô E7 chứa công thức"), List.of("Phân cảnh, dòng 12: x", "Phân cảnh: cảnh “a” có góp ý",
            "Phân cảnh, dòng 5: y", "Phân cảnh, dòng 7: thời lượng “?”"))).containsExactly("Phân cảnh, dòng 5: y", "Phân cảnh, dòng 7: ô E7 chứa công thức",
            "Phân cảnh, dòng 12: x", "Phân cảnh: cảnh “a” có góp ý");
    }

    /** A number too long to write out is a mistake with its row, not a server without memory. */
    @Test
    void hugeNumbersAreMistakes() throws Exception {
        scenes(template(STEM).set(SCENES, 5, 'E', new java.math.BigDecimal("1E+999999999")).set(SCENES, 10, 'G', "1s | 1E+999999999\n2s | 7"));
        assertThat(errors).hasSize(2);
        assertThat(errors.get(0)).startsWith("Phân cảnh, dòng 5: thời lượng “1E+999999999”");
        assertThat(errors.get(1)).startsWith("Phân cảnh, dòng 10: số liệu “1s”");
    }

    /** XML inside the file may not define entities, so it can neither read server files nor grow. */
    @Test
    void entitiesInsideTheFileAreNotResolved() throws Exception {
        var secret = java.nio.file.Files.writeString(java.nio.file.Files.createTempFile("stem", ".txt"), "BI-MAT");
        var out = new ByteArrayOutputStream();
        try (var in = new java.util.zip.ZipInputStream(getClass().getResourceAsStream("/workbook/saved-by-excel.xlsx")); var zip = new java.util.zip.ZipOutputStream(out)) {
            for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                var part = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                if (entry.getName().equals("xl/sharedStrings.xml")) {
                    int root = part.indexOf("<sst");
                    assertThat(part).contains("Cảnh a");
                    part = part.substring(0, root) + "<!DOCTYPE sst [<!ENTITY x SYSTEM \"" + secret.toUri() + "\">]>" + part.substring(root).replace("Cảnh a", "&x;");
                }
                zip.putNextEntry(new java.util.zip.ZipEntry(entry.getName()));
                zip.write(part.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        try {
            assertThat(open(out.toByteArray()).sheet(SCENES).lines().toString()).doesNotContain("BI-MAT");
        } catch (ApiException refused) {
            assertThat(refused.getCode()).isEqualTo("WORKBOOK_UNREADABLE");
        } finally {
            java.nio.file.Files.delete(secret);
        }
    }

    private static byte[] zip(String entry, int size) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(out)) {
            zip.putNextEntry(new java.util.zip.ZipEntry(entry));
            zip.write(new byte[size]);
        }
        return out.toByteArray();
    }
}
