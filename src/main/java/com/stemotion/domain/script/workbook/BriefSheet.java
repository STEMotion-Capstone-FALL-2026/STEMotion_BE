package com.stemotion.domain.script.workbook;

import com.stemotion.domain.script.workbook.WorkbookDtos.BriefChange;
import com.stemotion.domain.script.workbook.WorkbookFile.Line;
import com.stemotion.domain.stem.StemDtos;
import com.stemotion.domain.stem.StemDtos.Brief;
import com.stemotion.domain.stem.StemDtos.ContextEntry;
import com.stemotion.domain.stem.StemDtos.Contribution;
import com.stemotion.domain.stem.StemDtos.Evidence;
import com.stemotion.domain.stem.StemDtos.LessonStep;
import com.stemotion.domain.stem.StemDtos.Objective;
import com.stemotion.domain.stem.StemDtos.Task;
import com.stemotion.domain.stem.StemDtos.UsageContext;
import org.dhatim.fastexcel.Worksheet;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * The sheet "Hồ sơ STEM". Every row carries a hidden mark that says what it is, so rows can be added
 * inside a table. Objectives and tasks are named MT1, NV1, … and the other tables point to those names;
 * steps point to scenes by the number written in the sheet "Phân cảnh".
 */
final class BriefSheet {

    static final String NAME = "Hồ sơ STEM";
    static final int COLUMNS = 8;

    private static final int MARK = 7;
    private static final int MAX_ROWS = 20;
    private static final int MAX_TEXT = 4000;

    private static final Map<String, String> CONTEXTS = ordered("IN_CLASS_SCREEN", "Chiếu chung trong lớp", "GROUP_PRACTICE", "Thực hành nhóm");
    private static final Map<String, String> COMPONENTS = ordered("S", "Khoa học (S)", "T", "Công nghệ (T)", "E", "Kỹ thuật (E)", "M", "Toán học (M)");
    private static final Map<String, String> STEPS = ordered(
        "OPENING_PROBLEM", "1. Mở đầu / Xác định vấn đề *",
        "BACKGROUND_KNOWLEDGE", "2. Nghiên cứu kiến thức nền",
        "PROPOSE_SOLUTION", "3. Đề xuất giải pháp",
        "SELECT_SOLUTION", "4. Lựa chọn giải pháp / Thiết kế",
        "BUILD_TEST", "5. Chế tạo / Thử nghiệm / Đánh giá",
        "CLOSING_SHARE_REFLECT", "6. Chia sẻ / Thảo luận / Vận dụng *");

    private BriefSheet() {}

    private static Map<String, String> ordered(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put(pairs[i], pairs[i + 1]);
        return map;
    }

    // ------------------------------------------------------------------ write

    /** @param sceneNumbers number of each current scene in the sheet "Phân cảnh", by scene id */
    static void write(Worksheet ws, String title, String lesson, Brief brief, Map<String, String> sceneNumbers) {
        int[] widths = {34, 40, 34, 28, 28, 34, 24, 4};
        for (int c = 0; c < widths.length; c++) ws.width(c, widths[c]);
        ws.value(0, 0, "Hồ sơ STEM: " + title);
        ws.value(1, 0, lesson);
        ws.value(2, 0, "Mục có dấu * cần có khi gửi duyệt; phần còn thiếu được liệt kê lúc xem trước. Lớp, môn và yêu cầu cần đạt lấy từ dự án, sửa ở đây không có tác dụng. "
            + "Để trống cả sheet thì hồ sơ STEM trên web giữ nguyên.");
        for (int r = 0; r < 3; r++) ws.range(r, 0, r, 6).merge();
        ws.range(0, 0, 0, 6).style().bold().fontSize(14).set();
        ws.range(1, 0, 2, 6).style().wrapText(true).verticalAlignment("top").set();
        ws.rowHeight(1, 34);
        ws.rowHeight(2, 34);

        var at = new int[] {4};
        section(ws, at, "INFO", "1. Thông tin chung", new String[0]);
        ContextEntry primary = brief.context() == null ? null : brief.context().primary();
        info(ws, at, "SCOPE", "Phạm vi bài giảng trong clip *", brief.scopeOfClip());
        info(ws, at, "SAFETY", "Lưu ý an toàn *", brief.safetyNotes());
        info(ws, at, "CONTEXT", "Bối cảnh học tập chính *", primary == null ? "" : CONTEXTS.get(primary.key()));
        Sheets.choice(ws, at[0] - 1, at[0] - 1, 1, List.copyOf(CONTEXTS.values()));

        Map<String, String> objectives = names("MT", brief.objectives(), Objective::key);
        Map<String, String> tasks = names("NV", brief.studentTasks(), Task::key);
        section(ws, at, "OBJ", "2. Mục tiêu học tập (cần ít nhất một) *", "Mã", "Học sinh làm được gì", "Biểu hiện quan sát được");
        for (int i = 0; i < Math.max(brief.objectives().size() + 2, 4); i++) {
            Objective o = i < brief.objectives().size() ? brief.objectives().get(i) : null;
            row(ws, at, "OBJ:" + (o == null ? "" : o.key()), 3, "MT" + (i + 1), o == null ? "" : o.learnerAction(), o == null ? "" : o.observableEvidence());
        }
        section(ws, at, "TASK", "3. Nhiệm vụ của học sinh (cần ít nhất một) *", "Mã", "Học sinh làm gì", "Giáo viên hỗ trợ", "Vật liệu", "An toàn", "Cách đánh giá", "Bối cảnh");
        int firstTask = at[0];
        for (int i = 0; i < Math.max(brief.studentTasks().size() + 2, 4); i++) {
            Task t = i < brief.studentTasks().size() ? brief.studentTasks().get(i) : null;
            if (t == null) row(ws, at, "TASK:", 7, "NV" + (i + 1));
            else row(ws, at, "TASK:" + t.key(), 7, "NV" + (i + 1), t.learnerAction(), t.teacherSupport(), t.materials(), t.safety(),
                t.assessmentEvidence(), CONTEXTS.getOrDefault(Objects.toString(t.executionContextKey(), ""), ""));
        }
        Sheets.choice(ws, firstTask, at[0] - 1, 6, List.copyOf(CONTEXTS.values()));
        section(ws, at, "CON", "4. Đóng góp của từng lĩnh vực", "Lĩnh vực", "Thể hiện trong bài thế nào", "Mục tiêu (mã, ví dụ MT1, MT2)", "Nhiệm vụ (mã, ví dụ NV1)");
        COMPONENTS.forEach((key, label) -> {
            Contribution c = brief.contributions().stream().filter(x -> key.equals(x.component())).findFirst().orElse(null);
            row(ws, at, "CON:" + key, 4, label, c == null ? "" : c.explanation(),
                c == null ? "" : refer(c.objectiveKeys(), objectives), c == null ? "" : refer(c.taskKeys(), tasks));
        });
        section(ws, at, "STEP", "5. Tiến trình bài học", "Bước", "Cảnh số (ví dụ 1, 2)", "Nhiệm vụ (mã)", "Mục tiêu (mã)");
        STEPS.forEach((key, label) -> {
            LessonStep s = brief.steps().stream().filter(x -> key.equals(x.stepKey())).findFirst().orElse(null);
            row(ws, at, "STEP:" + key, 4, label, s == null ? "" : refer(s.sceneIds(), sceneNumbers),
                s == null || s.activityKey() == null ? "" : tasks.getOrDefault(s.activityKey(), ""), s == null ? "" : refer(s.objectiveKeys(), objectives));
        });
        ws.hideColumn(MARK);
    }

    private static void section(Worksheet ws, int[] at, String mark, String title, String... header) {
        at[0]++;
        ws.value(at[0], 0, title);
        ws.value(at[0], MARK, "SECTION:" + mark);
        ws.range(at[0], 0, at[0], 0).style().bold().fontSize(12).set();
        at[0]++;
        if (header.length == 0) return;
        for (int c = 0; c < header.length; c++) ws.value(at[0], c, header[c]);
        ws.value(at[0], MARK, "HEADER");
        Sheets.header(ws, at[0], 0, header.length - 1);
        at[0]++;
    }

    private static void info(Worksheet ws, int[] at, String mark, String label, String value) {
        row(ws, at, "INFO:" + mark, 7, label, value);
        ws.range(at[0] - 1, 1, at[0] - 1, 6).merge();
    }

    private static void row(Worksheet ws, int[] at, String mark, int width, String... values) {
        ws.range(at[0], 0, at[0], width - 1).style().format("@").wrapText(true).verticalAlignment("top").borderStyle("thin").borderColor("CBD5E1").set();
        for (int c = 0; c < values.length; c++) if (values[c] != null) ws.value(at[0], c, WorkbookFile.clean(values[c]));
        ws.value(at[0], MARK, mark);
        at[0]++;
    }

    private static <T> Map<String, String> names(String prefix, List<T> items, Function<T, String> key) {
        Map<String, String> names = new LinkedHashMap<>();
        for (T item : items) names.put(key.apply(item), prefix + (names.size() + 1));
        return names;
    }

    private static String refer(List<String> keys, Map<String, String> names) {
        return keys == null ? "" : String.join(", ", keys.stream().map(names::get).filter(Objects::nonNull).toList());
    }

    // ------------------------------------------------------------------ read

    /** The sheet with its links checked; {@link #brief} turns it into a brief once the scenes have their ids. */
    static final class Parsed {
        private final Map<String, String> info = new LinkedHashMap<>();
        private final List<Objective> objectives = new ArrayList<>();
        private final List<Task> tasks = new ArrayList<>();
        private final List<Contribution> contributions = new ArrayList<>();
        private final Map<String, StepLink> steps = new LinkedHashMap<>();
        private boolean filled;

        /** False when every cell is empty: the brief on the web is then left alone. */
        boolean filled() {
            return filled;
        }

        Brief brief(Brief old, Map<String, String> sceneIds) {
            ContextEntry before = old.context() == null ? null : old.context().primary();
            String context = info.getOrDefault("CONTEXT", "");
            ContextEntry primary = context.isEmpty() ? null : before != null && context.equals(before.key()) ? before : new ContextEntry(context, null, null);
            List<ContextEntry> secondary = old.context() == null || old.context().secondary() == null ? List.of() : old.context().secondary();
            if (primary != null) secondary = secondary.stream().filter(c -> !primary.key().equals(c.key())).toList();
            List<LessonStep> lesson = new ArrayList<>();
            steps.forEach((key, link) -> {
                LessonStep same = old.steps().stream().filter(s -> key.equals(s.stepKey())).findFirst().orElse(null);
                if (same == null && link.empty()) return;
                lesson.add(new LessonStep(key, link.scenes().stream().map(sceneIds::get).toList(),
                    keep(same == null ? null : same.activityKey(), link.task()), link.objectives()));
            });
            return new Brief(old.policyVersionId(), old.topicVersionId(), old.gradeKey(), old.subjectKeys(), old.outcomeIds(),
                keep(old.scopeOfClip(), info.getOrDefault("SCOPE", "")), new UsageContext(primary, secondary),
                old.distributionChannels().isEmpty() ? List.of("DEPARTMENT_LIBRARY") : old.distributionChannels(),
                objectives, tasks, contributions, keep(old.safetyNotes(), info.getOrDefault("SAFETY", "")), old.rawLegacy(), lesson);
        }
    }

    private record StepLink(List<String> scenes, String task, List<String> objectives) {
        boolean empty() {
            return scenes.isEmpty() && task.isEmpty() && objectives.isEmpty();
        }
    }

    /** The stored text when the cell still shows it, so an untouched cell never counts as a change. */
    private static String keep(String stored, String typed) {
        if (WorkbookFile.clean(stored).equals(typed)) return stored;
        return typed.isEmpty() ? null : typed;
    }

    static Parsed read(List<Line> lines, Brief old, List<Evidence> evidence, Set<String> sceneNumbers, List<String> errors) {
        var parsed = new Parsed();
        Map<String, List<Line>> tables = new LinkedHashMap<>();
        String section = null;
        for (Line line : lines) {
            String mark = line.at(MARK);
            if (mark.startsWith("SECTION:")) {
                section = mark.substring(8);
                tables.put(section, new ArrayList<>());
            } else if (section != null && !mark.equals("HEADER")) {
                tables.get(section).add(line);
            }
        }
        if (!tables.keySet().equals(Set.of("INFO", "OBJ", "TASK", "CON", "STEP"))) {
            errors.add(NAME + ": bố cục sheet đã bị đổi. Hãy tải lại file mẫu, hoặc xoá sheet này nếu chỉ nhập phân cảnh.");
            return parsed;
        }

        for (Line line : tables.get("INFO")) if (line.at(MARK).startsWith("INFO:")) parsed.info.put(line.at(MARK).substring(5), line.at(1));
        String context = parsed.info.getOrDefault("CONTEXT", "");
        if (!context.isEmpty()) {
            String key = keyOf(CONTEXTS, context);
            if (key == null) errors.add(NAME + ": bối cảnh học tập chính “" + context + "” không có trong danh sách");
            parsed.info.put("CONTEXT", key == null ? "" : key);
        }
        Set<String> contexts = new LinkedHashSet<>();
        if (!parsed.info.getOrDefault("CONTEXT", "").isEmpty()) contexts.add(parsed.info.get("CONTEXT"));
        if (old.context() != null && old.context().secondary() != null) old.context().secondary().forEach(c -> contexts.add(c.key()));

        Map<String, String> objectives = new LinkedHashMap<>(), tasks = new LinkedHashMap<>();
        table(tables.get("OBJ"), "OBJ", "MT", "mục tiêu", 2, old.objectives().stream().map(Objective::key).toList(), objectives, errors, (line, key) -> {
            Objective o = old.objectives().stream().filter(x -> x.key().equals(key)).findFirst().orElse(null);
            parsed.objectives.add(new Objective(key, o == null ? null : o.outcomeId(), keep(o == null ? null : o.learnerAction(), line.at(1)),
                keep(o == null ? null : o.observableEvidence(), line.at(2))));
        });
        table(tables.get("TASK"), "TASK", "NV", "nhiệm vụ", 5, old.studentTasks().stream().map(Task::key).toList(), tasks, errors, (line, key) -> {
            Task t = old.studentTasks().stream().filter(x -> x.key().equals(key)).findFirst().orElse(null);
            String place = line.at(6).isEmpty() ? parsed.info.getOrDefault("CONTEXT", "") : keyOf(CONTEXTS, line.at(6));
            if (place == null || !place.isEmpty() && !contexts.contains(place)) {
                errors.add(WorkbookFile.where(NAME, line.number()) + "bối cảnh “" + line.at(6) + "” phải là bối cảnh chính ở mục 1"
                    + (contexts.size() > 1 ? " hoặc bối cảnh phụ của hồ sơ" : ""));
            }
            parsed.tasks.add(new Task(key, keep(t == null ? null : t.learnerAction(), line.at(1)), keep(t == null ? null : t.teacherSupport(), line.at(2)),
                keep(t == null ? null : t.materials(), line.at(3)), keep(t == null ? null : t.safety(), line.at(4)),
                keep(t == null ? null : t.assessmentEvidence(), line.at(5)), place == null || place.isEmpty() ? null : place));
        });
        for (Line line : tables.get("CON")) {
            if (!line.at(MARK).startsWith("CON:") || line.blank(1, 3)) continue;
            String key = line.at(MARK).substring(4);
            Contribution c = old.contributions().stream().filter(x -> key.equals(x.component())).findFirst().orElse(null);
            if (line.at(1).isEmpty()) errors.add(WorkbookFile.where(NAME, line.number()) + "thiếu phần “Thể hiện trong bài thế nào”");
            parsed.contributions.add(new Contribution(key, keep(c == null ? null : c.explanation(), line.at(1)),
                links(line, 2, objectives, "mục tiêu", errors), links(line, 3, tasks, "nhiệm vụ", errors)));
        }
        Map<String, String> scenes = new LinkedHashMap<>();
        sceneNumbers.forEach(number -> scenes.put(number, number));
        for (Line line : tables.get("STEP")) {
            if (!line.at(MARK).startsWith("STEP:")) continue;
            List<String> task = links(line, 2, tasks, "nhiệm vụ", errors);
            if (task.size() > 1) errors.add(WorkbookFile.where(NAME, line.number()) + "mỗi bước chỉ gắn một nhiệm vụ");
            parsed.steps.put(line.at(MARK).substring(5), new StepLink(links(line, 1, scenes, "cảnh số", errors),
                task.isEmpty() ? "" : task.get(0), links(line, 3, objectives, "mục tiêu", errors)));
        }
        parsed.filled = parsed.info.values().stream().anyMatch(v -> !v.isEmpty()) || !parsed.objectives.isEmpty() || !parsed.tasks.isEmpty()
            || !parsed.contributions.isEmpty() || parsed.steps.values().stream().anyMatch(s -> !s.empty());
        if (parsed.filled) evidenceKept(parsed, evidence, errors);
        lines.stream().flatMap(line -> line.cells().values().stream().filter(text -> text.length() > MAX_TEXT)
            .map(text -> WorkbookFile.where(NAME, line.number()) + "nội dung dài quá " + MAX_TEXT + " ký tự")).distinct().forEach(errors::add);
        return parsed;
    }

    /** Minh chứng are edited on the web only, so what they point to has to stay. */
    private static void evidenceKept(Parsed parsed, List<Evidence> evidence, List<String> errors) {
        boolean lostTask = evidence.stream().anyMatch(e -> e.taskKey() != null && parsed.tasks.stream().noneMatch(t -> t.key().equals(e.taskKey())));
        boolean lostObjective = evidence.stream().anyMatch(e -> e.objectiveKey() != null && parsed.objectives.stream().noneMatch(o -> o.key().equals(e.objectiveKey())));
        if (lostTask || lostObjective) {
            errors.add(NAME + ": một " + (lostTask ? "nhiệm vụ" : "mục tiêu") + " đang được minh chứng STEM dùng đã bị xoá. Hãy giữ lại, hoặc gỡ minh chứng đó trên web trước.");
        }
    }

    private interface RowReader {
        void read(Line line, String key);
    }

    /** Reads a table of named rows; {@code names} gets the key behind each name (MT1, NV1, …). */
    private static void table(List<Line> lines, String mark, String prefix, String what, int lastColumn, List<String> oldKeys,
                              Map<String, String> names, List<String> errors, RowReader reader) {
        Set<String> used = new LinkedHashSet<>();
        int next = 1;
        for (Line line : lines) {
            if (line.blank(1, lastColumn)) continue;
            String key = line.at(MARK).startsWith(mark + ":") ? line.at(MARK).substring(mark.length() + 1) : "";
            if (!oldKeys.contains(key) || used.contains(key)) {
                do key = mark + next++; while (oldKeys.contains(key) || used.contains(key));
            }
            used.add(key);
            String name = WorkbookFile.plain(line.at(0));
            if (name.isEmpty()) errors.add(WorkbookFile.where(NAME, line.number()) + "thiếu mã " + what + " (ví dụ " + prefix + used.size() + ")");
            else if (names.putIfAbsent(name, key) != null) errors.add(WorkbookFile.where(NAME, line.number()) + "mã " + line.at(0) + " bị trùng");
            if (used.size() > MAX_ROWS) {
                errors.add(WorkbookFile.where(NAME, line.number()) + "có tối đa " + MAX_ROWS + " " + what);
                return;
            }
            reader.read(line, key);
        }
    }

    private static List<String> links(Line line, int column, Map<String, String> names, String what, List<String> errors) {
        List<String> keys = new ArrayList<>();
        for (String name : line.at(column).split("[,;\\s]+")) {
            if (name.isEmpty()) continue;
            String key = names.get(WorkbookFile.plain(name));
            if (key == null) errors.add(WorkbookFile.where(NAME, line.number()) + "không có " + what + " “" + name + "”");
            else if (!keys.contains(key)) keys.add(key);
        }
        return keys;
    }

    private static String keyOf(Map<String, String> labels, String typed) {
        return labels.entrySet().stream().filter(e -> WorkbookFile.same(e.getValue(), typed)).map(Map.Entry::getKey).findFirst().orElse(null);
    }

    // ------------------------------------------------------------------ compare

    /** @param scenes what to call a scene, by id: its place after the import */
    static List<BriefChange> changes(Brief before, Brief after, Map<String, String> scenes) {
        Map<String, String> left = describe(before, scenes), right = describe(after, scenes);
        Set<String> labels = new LinkedHashSet<>(right.keySet());
        labels.addAll(left.keySet());
        return labels.stream().filter(label -> !Objects.equals(left.get(label), right.get(label)))
            .map(label -> new BriefChange(label, left.get(label), right.get(label))).toList();
    }

    private static Map<String, String> describe(Brief b, Map<String, String> scenes) {
        Map<String, String> lines = new LinkedHashMap<>();
        if (b == null) return lines;
        Map<String, String> objectives = names("MT", b.objectives(), Objective::key), tasks = names("NV", b.studentTasks(), Task::key);
        put(lines, "Phạm vi bài giảng trong clip", b.scopeOfClip());
        put(lines, "Lưu ý an toàn", b.safetyNotes());
        if (b.context() != null && b.context().primary() != null) put(lines, "Bối cảnh học tập chính", CONTEXTS.get(b.context().primary().key()));
        for (Objective o : b.objectives()) put(lines, "Mục tiêu " + objectives.get(o.key()), paragraph("", o.learnerAction(), "Biểu hiện: ", o.observableEvidence()));
        for (Task t : b.studentTasks()) {
            put(lines, "Nhiệm vụ " + tasks.get(t.key()), paragraph("", t.learnerAction(), "Giáo viên hỗ trợ: ", t.teacherSupport(), "Vật liệu: ", t.materials(),
                "An toàn: ", t.safety(), "Cách đánh giá: ", t.assessmentEvidence(), "Bối cảnh: ", CONTEXTS.get(Objects.toString(t.executionContextKey(), ""))));
        }
        for (Contribution c : b.contributions()) {
            put(lines, "Đóng góp " + COMPONENTS.get(c.component()), paragraph("", c.explanation(), "Mục tiêu: ", refer(c.objectiveKeys(), objectives), "Nhiệm vụ: ", refer(c.taskKeys(), tasks)));
        }
        for (LessonStep s : b.steps()) {
            String label = STEPS.getOrDefault(Objects.toString(s.stepKey(), ""), "").replace(" *", "");
            put(lines, "Bước " + label, paragraph("Cảnh ", refer(s.sceneIds(), scenes), "Nhiệm vụ: ", s.activityKey() == null ? null : tasks.get(s.activityKey()), "Mục tiêu: ", refer(s.objectiveKeys(), objectives)));
        }
        return lines;
    }

    private static void put(Map<String, String> lines, String label, String text) {
        if (text != null && !text.isBlank()) lines.put(label, WorkbookFile.clean(text));
    }

    private static String paragraph(String... labelled) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < labelled.length; i += 2) if (labelled[i + 1] != null && !labelled[i + 1].isBlank()) parts.add(labelled[i] + labelled[i + 1]);
        return String.join("\n", parts);
    }

    static Brief empty() {
        return StemDtos.empty();
    }
}
