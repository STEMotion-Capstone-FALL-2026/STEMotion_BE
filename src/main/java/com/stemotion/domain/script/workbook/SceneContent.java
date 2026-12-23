package com.stemotion.domain.script.workbook;

import com.stemotion.core.enums.StemEnums.SceneType;
import com.stemotion.domain.ai.service.StemIconCatalog;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * How the content a scene shows on screen is written in four cells: the main line, the points (one per
 * line, parts separated by "|"), the right answer and the closing note. Both directions live here, so a
 * downloaded cell reads back as the same content.
 */
final class SceneContent {

    private SceneContent() {}

    record Cells(String main, String points, String answer, String note) {}

    /** A kind of scene that can be written in Excel, with what each cell means. Null: the cell is not used. */
    record Guide(SceneType type, String main, String points, String answer, String note) {}

    static final Map<SceneType, String> LABELS = new LinkedHashMap<>();
    static final List<Guide> GUIDES = List.of(
        new Guide(SceneType.TITLE_HERO, "Phụ đề. Ví dụ: Vì sao đi trên băng dễ trượt?", null, null, null),
        new Guide(SceneType.ILLUSTRATED_EXPLAINER, "Ý chính. Ví dụ: Lực ma sát cản trở chuyển động",
            "1 đến 6 hình: tên hình | chú thích. Ví dụ: Ô tô | Lốp xe bám đường. Tên hình lấy ở cột bên phải.", null, "Chú thích chung của hình (có thể để trống)"),
        new Guide(SceneType.MATH_FORMULA, "Công thức viết bằng LaTeX. Ví dụ: F_{ms} = \\mu N",
            "Các bước: tên bước | công thức | giải thích. Ví dụ: Áp lực | N = mg | Trên mặt phẳng ngang", null, null),
        new Guide(SceneType.CHEMICAL_REACTION, "Phương trình. Ví dụ: Fe + 2HCl \\rightarrow FeCl_2 + H_2",
            "Ba dòng, mỗi dòng bắt đầu bằng: Chất tham gia: … / Sản phẩm: … / Điều kiện: …", null, "Hiện tượng quan sát được"),
        new Guide(SceneType.PROCESS_TIMELINE, "Tên quy trình", "Từ 2 giai đoạn: tên giai đoạn | mô tả", null, null),
        new Guide(SceneType.DATA_CHART, "Cột hoặc Đường | tên trục ngang | tên trục dọc. Ví dụ: Cột | Bề mặt | Lực ma sát (N)",
            "Từ 2 số liệu: nhãn | giá trị. Ví dụ: Gỗ | 3,5", null, null),
        new Guide(SceneType.COMPARISON_SPLIT, "Hai nội dung: A | B. Ví dụ: Ma sát trượt | Ma sát lăn",
            "Mỗi dòng: ý của A | ý của B", null, "Kết luận"),
        new Guide(SceneType.STEM_QUIZ, "Câu hỏi", "Từ 2 phương án, mỗi dòng một phương án", "A, B, C, … theo thứ tự dòng", "Giải thích đáp án"),
        new Guide(SceneType.OUTRO, "Bài học tiếp theo (có thể để trống)", "Các ý cần nhớ, mỗi dòng một ý", null, null));

    private static final String ON_WEB = "(phần hình sửa trên web)";
    private static final String REACTANTS = "Chất tham gia", PRODUCTS = "Sản phẩm", CONDITION = "Điều kiện";

    static {
        LABELS.put(SceneType.TITLE_HERO, "Mở đầu bài học");
        LABELS.put(SceneType.ILLUSTRATED_EXPLAINER, "Hoạt họa Khái niệm");
        LABELS.put(SceneType.MATH_FORMULA, "Công thức Toán");
        LABELS.put(SceneType.CHEMICAL_REACTION, "Phản ứng Hóa học");
        LABELS.put(SceneType.PROCESS_TIMELINE, "Quy trình & Chu trình");
        LABELS.put(SceneType.DATA_CHART, "Biểu đồ Số liệu");
        LABELS.put(SceneType.COMPARISON_SPLIT, "So sánh Đối chiếu");
        LABELS.put(SceneType.STEM_QUIZ, "Trắc nghiệm STEM");
        LABELS.put(SceneType.OUTRO, "Tổng kết bài học");
        LABELS.put(SceneType.GEOMETRY_SPACE, "Hình học & Tọa độ");
        LABELS.put(SceneType.DIAGRAM_EXPLAINER, "Sơ đồ Minh họa");
        LABELS.put(SceneType.ALGORITHM_WALKTHROUGH, "Mô phỏng Thuật toán");
        LABELS.put(SceneType.COMPOSED, "Lắp ghép Tự do");
    }

    static SceneType typeOf(String label) {
        return LABELS.entrySet().stream().filter(e -> WorkbookFile.same(e.getValue(), label)).map(Map.Entry::getKey)
            .findFirst().orElse(null);
    }

    static boolean writable(SceneType type) {
        return GUIDES.stream().anyMatch(guide -> guide.type() == type);
    }

    // ------------------------------------------------------------------ scene to cells

    static Cells show(SceneType type, Map<String, Object> p) {
        return switch (type) {
            case TITLE_HERO -> cells(text(p, "subtitle"), "", "", "");
            case ILLUSTRATED_EXPLAINER -> cells(text(p, "headline"), lines(maps(p, "icons"),
                icon -> StemIconCatalog.label(text(icon, "name")), icon -> text(icon, "label")), "", text(p, "caption"));
            case MATH_FORMULA -> cells(text(p, "latex"), lines(maps(p, "steps"),
                step -> text(step, "label"), step -> text(step, "latexSnippet"), step -> text(step, "explanation")), "", "");
            case CHEMICAL_REACTION -> cells(text(p, "equation"), REACTANTS + ": " + text(p, "reactants") + "\n"
                + PRODUCTS + ": " + text(p, "products") + "\n" + CONDITION + ": " + text(p, "condition"), "", text(p, "observation"));
            case PROCESS_TIMELINE -> cells(text(p, "processTitle"), lines(maps(p, "stages"),
                stage -> text(stage, "title"), stage -> text(stage, "description")), "", "");
            case DATA_CHART -> cells(row("line".equals(p.get("chartType")) ? "Đường" : "Cột", text(p, "xAxisLabel"), text(p, "yAxisLabel")),
                lines(maps(p, "dataPoints"), point -> text(point, "label"), point -> number(point.get("value"))), "", "");
            case COMPARISON_SPLIT -> comparison(map(p, "topicA"), map(p, "topicB"), text(p, "conclusion"));
            case STEM_QUIZ -> cells(text(p, "question"), String.join("\n", texts(p, "options")),
                p.get("correctIndex") instanceof Number n ? String.valueOf((char) ('A' + n.intValue())) : "", text(p, "explanation"));
            case OUTRO -> cells(text(p, "nextLessonSuggestion"), String.join("\n", texts(p, "summaryPoints")), "", "");
            default -> cells(ON_WEB, "", "", "");
        };
    }

    private static Cells comparison(Map<String, Object> a, Map<String, Object> b, String conclusion) {
        List<String> left = texts(a, "points"), right = texts(b, "points");
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < Math.max(left.size(), right.size()); i++) {
            rows.add((i < left.size() ? left.get(i) : "") + " | " + (i < right.size() ? right.get(i) : ""));
        }
        return cells(text(a, "title") + " | " + text(b, "title"), String.join("\n", rows), "", conclusion);
    }

    // ------------------------------------------------------------------ cells to scene

    /** What a new scene needs besides the cells. */
    record Lesson(String subject, String gradeLevel, String ownerName) {}

    /** Writes the cells into the scene's props, keeping what the cells do not cover (colours, layout, motion). */
    static void fill(SceneType type, Cells c, Map<String, Object> p, Lesson lesson, Consumer<String> problem) {
        switch (type) {
            case TITLE_HERO -> {
                p.put("subtitle", required(c.main(), "phụ đề ở cột Nội dung chính", problem));
                p.putIfAbsent("subject", lesson.subject());
                p.putIfAbsent("gradeLevel", lesson.gradeLevel());
                p.putIfAbsent("badgeText", "Bài học STEM");
            }
            case ILLUSTRATED_EXPLAINER -> illustrated(c, p, problem);
            case MATH_FORMULA -> {
                p.put("latex", required(c.main(), "công thức ở cột Nội dung chính", problem));
                // A formula may itself hold "|x|", so here the separator is "|" with a space on both sides.
                p.put("steps", rows(c.points(), "(?<=\\s)\\|(?=\\s)", maps(p, "steps"), "label", "latexSnippet", "explanation"));
            }
            case CHEMICAL_REACTION -> reaction(c, p, problem);
            case PROCESS_TIMELINE -> {
                p.put("processTitle", required(c.main(), "tên quy trình ở cột Nội dung chính", problem));
                List<Map<String, Object>> stages = rows(c.points(), "\\|", maps(p, "stages"), "title", "description");
                if (stages.size() < 2) problem.accept("cần ít nhất 2 giai đoạn ở cột Các ý");
                for (int i = 0; i < stages.size(); i++) {
                    stages.get(i).put("stageNumber", i + 1);
                    stages.get(i).putIfAbsent("badge", "Giai đoạn " + (i + 1));
                }
                p.put("stages", stages);
            }
            case DATA_CHART -> chart(c, p, problem);
            case COMPARISON_SPLIT -> compare(c, p, problem);
            case STEM_QUIZ -> quiz(c, p, problem);
            case OUTRO -> {
                p.put("nextLessonSuggestion", c.main());
                List<String> points = split(c.points());
                if (points.isEmpty()) problem.accept("thiếu các ý cần nhớ ở cột Các ý");
                p.put("summaryPoints", points);
                p.putIfAbsent("instructorName", lesson.ownerName());
            }
            default -> problem.accept("loại cảnh “" + LABELS.get(type) + "” chỉ sửa được tiêu đề, lời thoại và thời lượng trong Excel; phần hình sửa trên web");
        }
    }

    private static void illustrated(Cells c, Map<String, Object> p, Consumer<String> problem) {
        p.put("headline", required(c.main(), "ý chính ở cột Nội dung chính", problem));
        List<Map<String, Object>> icons = rows(c.points(), "\\|", maps(p, "icons"), "name", "label");
        if (icons.isEmpty() || icons.size() > 6) problem.accept("cần 1 đến 6 hình ở cột Các ý");
        for (Map<String, Object> icon : icons) {
            String typed = text(icon, "name"), name = StemIconCatalog.byLabel(typed);
            if (name == null) problem.accept("không có hình tên “" + typed + "”; tên hình lấy ở bảng bên phải");
            else icon.put("name", name);
            if (text(icon, "label").isEmpty()) icon.put("label", StemIconCatalog.label(name == null ? typed : name));
        }
        p.put("icons", icons);
        if (c.note().isEmpty()) p.remove("caption");
        else p.put("caption", c.note());
        p.putIfAbsent("ambience", "space");
        Object layout = p.get("layout");
        if (layout == null || icons.size() < 2 && List.of("exchange", "zoom").contains(layout)) {
            p.put("layout", icons.size() > 1 ? "row" : "focus");
        }
    }

    private static void reaction(Cells c, Map<String, Object> p, Consumer<String> problem) {
        p.put("equation", required(c.main(), "phương trình ở cột Nội dung chính", problem));
        Map<String, String> found = new LinkedHashMap<>();
        for (String line : split(c.points())) {
            String key = List.of(REACTANTS, PRODUCTS, CONDITION).stream()
                .filter(k -> WorkbookFile.plain(line).startsWith(WorkbookFile.plain(k) + ":")).findFirst().orElse(null);
            if (key == null) problem.accept("cột Các ý: dòng “" + line + "” cần bắt đầu bằng Chất tham gia:, Sản phẩm: hoặc Điều kiện:");
            else found.put(key, line.substring(line.indexOf(':') + 1).strip());
        }
        for (String key : List.of(REACTANTS, PRODUCTS)) {
            if (found.getOrDefault(key, "").isEmpty()) problem.accept("cột Các ý thiếu dòng “" + key + ": …”");
        }
        p.put("reactants", found.getOrDefault(REACTANTS, ""));
        p.put("products", found.getOrDefault(PRODUCTS, ""));
        p.put("condition", found.getOrDefault(CONDITION, ""));
        p.put("observation", c.note());
    }

    private static void chart(Cells c, Map<String, Object> p, Consumer<String> problem) {
        String[] head = part(c.main(), "\\|", 3);
        boolean line = WorkbookFile.same(head[0], "Đường");
        if (!line && !WorkbookFile.same(head[0], "Cột") || head[1].isEmpty() || head[2].isEmpty()) {
            problem.accept("cột Nội dung chính cần dạng: Cột | tên trục ngang | tên trục dọc (hoặc Đường | … | …)");
        }
        p.put("chartType", line ? "line" : "bar");
        p.put("xAxisLabel", head[1]);
        p.put("yAxisLabel", head[2]);
        List<Map<String, Object>> points = rows(c.points(), "\\|", maps(p, "dataPoints"), "label", "value");
        if (points.size() < 2) problem.accept("cần ít nhất 2 số liệu ở cột Các ý");
        for (Map<String, Object> point : points) {
            BigDecimal value = decimal(text(point, "value"));
            if (value == null) problem.accept("số liệu “" + text(point, "label") + "” cần dạng: nhãn | giá trị, giá trị là số");
            else point.put("value", value);
        }
        p.put("dataPoints", points);
    }

    private static void compare(Cells c, Map<String, Object> p, Consumer<String> problem) {
        String[] titles = part(c.main(), "\\|", 2);
        if (titles[0].isEmpty() || titles[1].isEmpty()) problem.accept("cột Nội dung chính cần hai nội dung so sánh: A | B");
        List<String> left = new ArrayList<>(), right = new ArrayList<>();
        for (String line : split(c.points())) {
            String[] sides = part(line, "\\|", 2);
            if (!sides[0].isEmpty()) left.add(sides[0]);
            if (!sides[1].isEmpty()) right.add(sides[1]);
        }
        if (left.isEmpty() || right.isEmpty()) problem.accept("cột Các ý cần ít nhất một ý cho mỗi bên: ý của A | ý của B");
        Map<String, Object> a = map(p, "topicA"), b = map(p, "topicB");
        a.put("title", titles[0]);
        a.put("points", left);
        a.putIfAbsent("badge", "");
        b.put("title", titles[1]);
        b.put("points", right);
        b.putIfAbsent("badge", "");
        p.put("topicA", a);
        p.put("topicB", b);
        p.put("conclusion", required(c.note(), "kết luận ở cột Giải thích / kết luận", problem));
    }

    private static void quiz(Cells c, Map<String, Object> p, Consumer<String> problem) {
        p.put("question", required(c.main(), "câu hỏi ở cột Nội dung chính", problem));
        List<String> options = split(c.points());
        // "A. …" typed in front of every option is a list marker, not part of the answer.
        boolean lettered = !options.isEmpty();
        for (int i = 0; i < options.size(); i++) lettered &= options.get(i).matches("(?i)" + (char) ('A' + i) + "\\s*[.)]\\s+.+");
        if (lettered) options = options.stream().map(o -> o.replaceFirst("^.\\s*[.)]\\s+", "")).toList();
        if (options.size() < 2 || options.size() > 6) problem.accept("cần 2 đến 6 phương án ở cột Các ý");
        String answer = c.answer().toUpperCase(java.util.Locale.ROOT);
        int index = answer.length() == 1 ? answer.charAt(0) - 'A' : -1;
        if (index < 0 || index >= options.size()) {
            problem.accept(answer.isEmpty() ? "thiếu đáp án đúng" : "đáp án đúng “" + c.answer() + "” không khớp phương án nào");
            index = 0;
        }
        p.put("options", new ArrayList<>(options));
        p.put("correctIndex", index);
        p.put("explanation", c.note());
        p.putIfAbsent("hint", "");
    }

    // ------------------------------------------------------------------ helpers

    private static Cells cells(String main, String points, String answer, String note) {
        return new Cells(WorkbookFile.clean(main), WorkbookFile.clean(points), answer, WorkbookFile.clean(note));
    }

    private static String required(String value, String what, Consumer<String> problem) {
        if (value.isEmpty()) problem.accept("thiếu " + what);
        return value;
    }

    static List<String> split(String cell) {
        return Arrays.stream(cell.split("\n")).map(line -> line.strip().replaceFirst("^[-•]\\s+", "")).filter(line -> !line.isEmpty()).toList();
    }

    private static String[] part(String line, String separator, int count) {
        String[] found = (" " + line + " ").split(separator, count);
        String[] parts = new String[count];
        for (int i = 0; i < count; i++) parts[i] = i < found.length ? found[i].strip() : "";
        return parts;
    }

    /** One map per line; a line keeps the other settings of the item that stood in its place. */
    private static List<Map<String, Object>> rows(String cell, String separator, List<Map<String, Object>> before, String... keys) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String line : split(cell)) {
            String[] parts = part(line, separator, keys.length);
            Map<String, Object> item = rows.size() < before.size() ? new LinkedHashMap<>(before.get(rows.size())) : new LinkedHashMap<>();
            for (int i = 0; i < keys.length; i++) item.put(keys[i], parts[i]);
            rows.add(item);
        }
        return rows;
    }

    @SafeVarargs
    private static String lines(List<Map<String, Object>> items, java.util.function.Function<Map<String, Object>, String>... parts) {
        return String.join("\n", items.stream()
            .map(item -> row(Arrays.stream(parts).map(part -> part.apply(item)).toArray(String[]::new))).toList());
    }

    private static String row(String... parts) {
        int last = parts.length;
        while (last > 1 && parts[last - 1].isEmpty()) last--;
        return String.join(" | ", Arrays.copyOf(parts, last)).strip();
    }

    private static String text(Map<String, Object> p, String key) {
        Object value = p.get(key);
        return value == null ? "" : value.toString().replace("\r\n", "\n").strip();
    }

    private static List<String> texts(Map<String, Object> p, String key) {
        return p.get(key) instanceof List<?> list ? list.stream().map(o -> String.valueOf(o).replaceAll("\\s*\\R\\s*", " ").strip()).toList() : List.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Map<String, Object> p, String key) {
        return p.get(key) instanceof Map<?, ?> m ? new LinkedHashMap<>((Map<String, Object>) m) : new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> maps(Map<String, Object> p, String key) {
        if (!(p.get(key) instanceof List<?> list)) return List.of();
        return list.stream().filter(Map.class::isInstance).map(m -> (Map<String, Object>) m).toList();
    }

    /** 3.5 is shown as "3,5", the way it is written in Vietnamese. */
    static String number(Object value) {
        try {
            return value == null ? "" : new BigDecimal(value.toString()).stripTrailingZeros().toPlainString().replace('.', ',');
        } catch (NumberFormatException e) {
            return value.toString();
        }
    }

    /** A number as people write it, "3,5" or "3.5"; null for anything else, powers of ten included. */
    static BigDecimal decimal(String typed) {
        String plain = typed.replace(" ", "").replace(',', '.');
        return plain.matches("-?\\d{1,15}(\\.\\d{1,15})?") ? new BigDecimal(plain) : null;
    }
}
