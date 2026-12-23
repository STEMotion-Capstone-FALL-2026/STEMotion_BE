package com.stemotion.domain.script.workbook;

import com.stemotion.core.enums.StemEnums.SceneType;
import com.stemotion.domain.ai.service.StemIconCatalog;
import com.stemotion.domain.script.dto.SceneDtos.SceneRequest;
import com.stemotion.domain.script.dto.SceneDtos.SceneResponse;
import com.stemotion.domain.script.workbook.SceneContent.Cells;
import com.stemotion.domain.script.workbook.WorkbookFile.Line;
import org.dhatim.fastexcel.Worksheet;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The sheet "Phân cảnh": one scene per row, in the order of the video. */
final class SceneSheet {

    static final String NAME = "Phân cảnh";
    /** Columns read back; the last one is hidden and says which scene a row came from. */
    static final int COLUMNS = 10;

    private static final int NUMBER = 0, TYPE = 1, TITLE = 2, NARRATION = 3, SECONDS = 4, MAIN = 5, POINTS = 6, ANSWER = 7, NOTE = 8, ORIGIN = 9;
    private static final int GUIDE = 11, ICONS = 17;
    private static final String[] HEADER = {"Cảnh số", "Loại cảnh *", "Tiêu đề *", "Lời thoại *", "Thời lượng (giây)",
        "Nội dung chính", "Các ý (mỗi dòng một ý, xuống dòng bằng Alt+Enter)", "Đáp án đúng", "Giải thích / kết luận", "Mã"};
    private static final int HEADER_ROW = 3;
    private static final int MAX_SCENES = 100;

    private SceneSheet() {}

    /** A scene of the current draft with the identity it keeps across versions. */
    record Current(String lineage, SceneResponse scene) {}

    /** A scene as the sheet describes it. {@code changed} compares it with the scene it came from. */
    record Row(int line, String number, SceneRequest request, boolean changed) {}

    record Parsed(List<Row> rows, Set<String> keptLineages) {}

    // ------------------------------------------------------------------ write

    static void write(Worksheet ws, String title, String lesson, String stamp, List<Current> scenes, int fps) {
        ws.value(0, 0, "Phân cảnh: " + title);
        ws.value(1, 0, lesson);
        ws.value(2, 0, "Mỗi dòng là một cảnh, thứ tự trong video là thứ tự dòng từ trên xuống. Cột có dấu * phải điền. "
            + "Thêm cảnh: điền dòng trống bên dưới. Bỏ cảnh: xoá nội dung cả dòng. Để trống thời lượng thì hệ thống tính theo lời thoại. "
            + "Cách điền từng loại cảnh ở bảng bên phải.");
        ws.value(0, ORIGIN, stamp);
        int[] widths = {8, 22, 30, 60, 12, 40, 50, 9, 34, 4, 2, 22, 44, 50, 26, 28, 2, 20};
        for (int c = 0; c < widths.length; c++) ws.width(c, widths[c]);
        for (int r = 0; r < 3; r++) ws.range(r, 0, r, NOTE).merge();
        ws.range(0, 0, 0, NOTE).style().bold().fontSize(14).set();
        ws.range(1, 0, 2, NOTE).style().wrapText(true).verticalAlignment("top").set();
        ws.rowHeight(1, 34);
        ws.rowHeight(2, 50);
        for (int c = 0; c < COLUMNS; c++) ws.value(HEADER_ROW, c, HEADER[c]);
        Sheets.header(ws, HEADER_ROW, 0, NOTE);
        ws.rowHeight(HEADER_ROW, 34);

        int last = HEADER_ROW + Math.max(scenes.size() + 10, 20);
        ws.range(HEADER_ROW + 1, 0, last, NOTE).style().format("@").wrapText(true).verticalAlignment("top").borderStyle("thin").borderColor("CBD5E1").set();
        ws.range(HEADER_ROW + 1, SECONDS, last, SECONDS).style().format("0.0").wrapText(true).verticalAlignment("top").borderStyle("thin").borderColor("CBD5E1").set();
        Sheets.choice(ws, HEADER_ROW + 1, last, TYPE, SceneContent.GUIDES.stream().map(g -> SceneContent.LABELS.get(g.type())).toList());
        for (int i = 0; i < scenes.size(); i++) {
            int r = HEADER_ROW + 1 + i;
            SceneResponse scene = scenes.get(i).scene();
            Cells cells = SceneContent.show(scene.getType(), scene.getProps());
            ws.value(r, NUMBER, String.valueOf(i + 1));
            ws.value(r, TYPE, SceneContent.LABELS.get(scene.getType()));
            ws.value(r, TITLE, WorkbookFile.clean(scene.getTitle()));
            ws.value(r, NARRATION, WorkbookFile.clean(scene.getNarration()));
            ws.value(r, SECONDS, seconds(scene, fps));
            ws.value(r, MAIN, cells.main());
            ws.value(r, POINTS, cells.points());
            ws.value(r, ANSWER, cells.answer());
            ws.value(r, NOTE, cells.note());
            ws.value(r, ORIGIN, scenes.get(i).lineage());
        }
        for (int i = scenes.size(); HEADER_ROW + 1 + i <= last; i++) ws.value(HEADER_ROW + 1 + i, NUMBER, String.valueOf(i + 1));
        ws.hideColumn(ORIGIN);
        ws.freezePane(TITLE + 1, HEADER_ROW + 1);

        String[] guide = {"Cách điền", "Nội dung chính", "Các ý", "Đáp án đúng", "Giải thích / kết luận"};
        for (int c = 0; c < guide.length; c++) ws.value(HEADER_ROW, GUIDE + c, guide[c]);
        Sheets.header(ws, HEADER_ROW, GUIDE, GUIDE + guide.length - 1);
        for (int i = 0; i < SceneContent.GUIDES.size(); i++) {
            var g = SceneContent.GUIDES.get(i);
            String[] cells = {SceneContent.LABELS.get(g.type()), g.main(), g.points(), g.answer(), g.note()};
            for (int c = 0; c < cells.length; c++) ws.value(HEADER_ROW + 1 + i, GUIDE + c, cells[c] == null ? "Để trống" : cells[c]);
        }
        ws.range(HEADER_ROW + 1, GUIDE, HEADER_ROW + SceneContent.GUIDES.size(), GUIDE + guide.length - 1).style()
            .wrapText(true).verticalAlignment("top").fontColor("475569").set();
        ws.value(HEADER_ROW, ICONS, "Tên hình");
        Sheets.header(ws, HEADER_ROW, ICONS, ICONS);
        List<String> icons = StemIconCatalog.labels();
        for (int i = 0; i < icons.size(); i++) ws.value(HEADER_ROW + 1 + i, ICONS, icons.get(i));
        ws.range(HEADER_ROW + 1, ICONS, HEADER_ROW + icons.size(), ICONS).style().fontColor("475569").set();
    }

    private static BigDecimal seconds(SceneResponse scene, int fps) {
        int frames = scene.getDurationInFrames() == null ? 0 : scene.getDurationInFrames();
        return BigDecimal.valueOf(frames).divide(BigDecimal.valueOf(fps), 1, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------------ read

    static Parsed read(List<Line> lines, List<Current> current, int fps, SceneContent.Lesson lesson,
                       List<String> errors, List<String> warnings) {
        Line header = lines.stream().filter(line -> WorkbookFile.same(line.at(TYPE), HEADER[TYPE])).findFirst().orElse(null);
        boolean intact = header != null;
        for (int c = 0; intact && c < NOTE; c++) intact = WorkbookFile.same(header.at(c), HEADER[c]);
        if (!intact) {
            errors.add(NAME + ": hàng tiêu đề cột đã bị đổi. Hãy tải lại file mẫu.");
            return new Parsed(List.of(), Set.of());
        }
        Map<String, SceneResponse> byLineage = new LinkedHashMap<>();
        current.forEach(c -> byLineage.put(c.lineage(), c.scene()));

        List<Row> rows = new ArrayList<>();
        Set<String> kept = new HashSet<>(), numbers = new HashSet<>();
        for (Line line : lines) {
            if (line.number() <= header.number() || line.blank(TYPE, NOTE)) continue;
            List<String> found = new ArrayList<>();
            if (rows.size() == MAX_SCENES) {
                errors.add(WorkbookFile.where(NAME, line.number()) + "kịch bản có tối đa " + MAX_SCENES + " cảnh");
                break;
            }
            SceneResponse origin = byLineage.get(line.at(ORIGIN));
            // A copied row carries the mark of the row it was copied from: the first keeps the scene, the rest are new.
            boolean copy = origin != null && !kept.add(line.at(ORIGIN));
            Row row = scene(line, origin, copy, fps, lesson, found, warnings);
            if (!row.number().isEmpty() && !numbers.add(row.number())) found.add("cảnh số " + row.number() + " bị trùng với một dòng ở trên");
            rows.add(row);
            found.forEach(problem -> errors.add(WorkbookFile.where(NAME, line.number()) + problem));
        }
        if (rows.isEmpty() && errors.isEmpty()) errors.add(NAME + ": chưa có cảnh nào.");
        return new Parsed(rows, kept);
    }

    private static Row scene(Line line, SceneResponse origin, boolean copy, int fps, SceneContent.Lesson lesson,
                             List<String> problems, List<String> warnings) {
        var request = new SceneRequest();
        // A name that is not a stored id tells the save that the scene is new.
        request.setId(origin != null && !copy ? origin.getId() : "excel-" + line.number());

        SceneType type = SceneContent.typeOf(line.at(TYPE));
        if (line.at(TYPE).isEmpty()) problems.add("thiếu loại cảnh");
        else if (type == null) problems.add("không có loại cảnh “" + line.at(TYPE) + "”; hãy chọn trong danh sách");
        boolean sameType = origin != null && origin.getType() == type;
        if (type != null && !sameType && !SceneContent.writable(type)) {
            problems.add("loại cảnh “" + SceneContent.LABELS.get(type) + "” cần dựng hình nên chỉ thêm được trên web");
            type = null;
        }
        request.setType(type);

        request.setTitle(line.at(TITLE));
        if (line.at(TITLE).isEmpty()) problems.add("thiếu tiêu đề");
        else if (line.at(TITLE).length() > 255) problems.add("tiêu đề dài quá 255 ký tự");
        request.setNarration(line.at(NARRATION));
        if (line.at(NARRATION).isEmpty()) problems.add("thiếu lời thoại");
        else if (line.at(NARRATION).length() > 4000) problems.add("lời thoại dài quá 4000 ký tự");

        Cells cells = new Cells(line.at(MAIN), line.at(POINTS), line.at(ANSWER), line.at(NOTE));
        Map<String, Object> props = request.getProps();
        if (sameType) props.putAll(origin.getProps());
        else props.put("motionVersion", 1);
        boolean contentChanged = type != null && !(sameType && cells.equals(SceneContent.show(type, props)));
        if (contentChanged) SceneContent.fill(type, cells, props, lesson, problems::add);

        boolean narrationChanged = origin == null || !WorkbookFile.clean(origin.getNarration()).equals(line.at(NARRATION));
        if (narrationChanged) {
            // The recorded voice and its captions say the old words.
            props.remove("narrationAudioUrl");
            props.remove("captionWords");
        }
        boolean lengthChanged = duration(line, origin, fps, request, problems, warnings);
        boolean changed = origin == null || copy || !sameType || contentChanged || narrationChanged || lengthChanged
            || !WorkbookFile.clean(origin.getTitle()).equals(line.at(TITLE));
        return new Row(line.number(), line.at(NUMBER), request, changed);
    }

    private static boolean duration(Line line, SceneResponse origin, int fps, SceneRequest request, List<String> problems, List<String> warnings) {
        int needed = narrationSeconds(line.at(NARRATION));
        String typed = line.at(SECONDS);
        if (typed.isEmpty()) {
            request.setDurationInFrames(needed * fps);
            return origin == null || !Integer.valueOf(needed * fps).equals(origin.getDurationInFrames());
        }
        BigDecimal seconds = SceneContent.decimal(typed);
        if (seconds == null || seconds.compareTo(BigDecimal.ONE) < 0 || seconds.compareTo(BigDecimal.valueOf(600)) > 0) {
            problems.add("thời lượng “" + typed + "” cần là số giây từ 1 đến 600, hoặc để trống");
            request.setDurationInFrames(needed * fps);
            return false;
        }
        boolean untouched = origin != null && seconds.compareTo(seconds(origin, fps)) == 0;
        request.setDurationInFrames(untouched ? origin.getDurationInFrames()
            : seconds.multiply(BigDecimal.valueOf(fps)).setScale(0, RoundingMode.HALF_UP).intValue());
        boolean sameWords = origin != null && WorkbookFile.clean(origin.getNarration()).equals(line.at(NARRATION));
        if (!(untouched && sameWords) && seconds.compareTo(BigDecimal.valueOf(needed)) < 0) {
            warnings.add(WorkbookFile.where(NAME, line.number()) + "lời thoại cần khoảng " + needed + " giây, dài hơn thời lượng "
                + SceneContent.number(seconds) + " giây");
        }
        return !untouched;
    }

    /** The same estimate as the studio: 2.3 words a second and a second to breathe, at least 4 seconds. */
    private static int narrationSeconds(String narration) {
        int words = narration.isBlank() ? 0 : narration.strip().split("\\s+").length;
        return words == 0 ? 5 : Math.max(4, (int) Math.ceil(words / 2.3) + 1);
    }
}
