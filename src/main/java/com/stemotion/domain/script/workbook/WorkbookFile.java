package com.stemotion.domain.script.workbook;

import com.stemotion.core.exception.ApiException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;
import org.dhatim.fastexcel.reader.Cell;
import org.dhatim.fastexcel.reader.CellType;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.dhatim.fastexcel.reader.Sheet;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * An uploaded .xlsx as plain text, row by row. Formulas are reported, never calculated, and a file with a
 * macro is refused, so nothing in the workbook ever runs.
 */
@Slf4j
final class WorkbookFile {

    static final long MAX_BYTES = 2L * 1024 * 1024;
    /** What the file may unpack to: a small file can be made to grow without end. */
    private static final long MAX_UNPACKED = 30L * 1024 * 1024;
    private static final int MAX_ROWS = 1000;
    private static final Pattern ROW = Pattern.compile("^[^:]*, dòng (\\d+): ");

    /** A row with its number as Excel shows it. Missing cells are empty text. */
    record Line(int number, Map<Integer, String> cells) {
        String at(int column) {
            return cells.getOrDefault(column, "");
        }

        boolean blank(int from, int to) {
            for (int c = from; c <= to; c++) if (!at(c).isEmpty()) return false;
            return true;
        }
    }

    record SheetText(List<Line> lines, List<String> problems) {}

    private final Map<String, SheetText> sheets = new TreeMap<>();

    private WorkbookFile() {}

    /** @param columns how many columns to read of each expected sheet, by its name */
    static WorkbookFile read(MultipartFile upload, Map<String, Integer> columns) {
        byte[] bytes = accept(upload);
        var file = new WorkbookFile();
        try (var workbook = new ReadableWorkbook(new ByteArrayInputStream(bytes))) {
            for (var expected : columns.entrySet()) {
                Sheet sheet = workbook.getSheets().filter(s -> same(s.getName(), expected.getKey())).findFirst().orElse(null);
                if (sheet != null) file.sheets.put(expected.getKey(), text(sheet, expected.getKey(), expected.getValue()));
            }
        } catch (IOException | RuntimeException damaged) {
            throw unreadable(damaged);
        }
        return file;
    }

    SheetText sheet(String name) {
        return sheets.get(name);
    }

    static boolean same(String a, String b) {
        return plain(a).equals(plain(b));
    }

    /** For comparing what a person typed with a label: composed letters, one space, no case. */
    static String plain(String text) {
        return Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFC)
            .replaceAll("[\\s\\u00A0]+", " ").strip().toLowerCase(Locale.ROOT);
    }

    /** Text as it is kept: composed letters, plain spaces and line breaks. Written cells go through it too. */
    static String clean(String text) {
        return text == null ? "" : Normalizer.normalize(text, Normalizer.Form.NFC)
            .replace("\r\n", "\n").replace('\r', '\n').replace('\u00A0', ' ').strip();
    }

    /**
     * The mistakes of one sheet from top to bottom. A row with a formula is reported for that alone: what
     * the empty answer of the formula then breaks would only repeat it.
     */
    static List<String> merge(List<String> formulas, List<String> found) {
        List<String> rows = formulas.stream().map(text -> text.substring(0, text.indexOf(": ") + 2)).toList();
        return Stream.concat(formulas.stream(), found.stream().filter(text -> rows.stream().noneMatch(text::startsWith)))
            .sorted(Comparator.comparingInt(WorkbookFile::rowOf)).collect(Collectors.toCollection(ArrayList::new));
    }

    private static int rowOf(String problem) {
        var row = ROW.matcher(problem);
        return row.find() ? Integer.parseInt(row.group(1)) : Integer.MAX_VALUE;
    }

    static String where(String sheet, int row) {
        return sheet + ", dòng " + row + ": ";
    }

    private static byte[] accept(MultipartFile upload) {
        String name = upload == null || upload.getOriginalFilename() == null ? "" : upload.getOriginalFilename();
        if (!name.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WORKBOOK_TYPE", "Chỉ nhận tệp .xlsx. Hãy dùng file mẫu tải từ dự án này.");
        }
        if (upload.getSize() > MAX_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "Tệp Excel vượt quá 2 MB.");
        }
        boolean workbook = false;
        byte[] bytes;
        try {
            bytes = upload.getBytes();
            // The table of contents at the end of the zip, as Excel reads it.
            try (var zip = ZipFile.builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(bytes)).get()) {
                long unpacked = 0;
                byte[] buffer = new byte[8192];
                for (var entry : Collections.list(zip.getEntries())) {
                    String part = entry.getName().toLowerCase(Locale.ROOT);
                    if (part.endsWith("vbaproject.bin")) {
                        throw new ApiException(HttpStatus.BAD_REQUEST, "WORKBOOK_TYPE", "Tệp có macro nên không được nhận.");
                    }
                    if (part.equals("xl/workbook.xml")) workbook = true;
                    try (var content = zip.getInputStream(entry)) {
                        for (int n = content.read(buffer); n > 0; n = content.read(buffer)) {
                            unpacked += n;
                            if (unpacked > MAX_UNPACKED) {
                                throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "Nội dung tệp Excel quá lớn.");
                            }
                        }
                    }
                }
            }
        } catch (IOException | IllegalArgumentException damaged) {
            throw unreadable(damaged);
        }
        if (!workbook) throw unreadable(null);
        return bytes;
    }

    private static ApiException unreadable(Exception cause) {
        log.warn("Workbook refused as unreadable: {}", cause == null ? "no xl/workbook.xml" : cause.toString());
        return new ApiException(HttpStatus.BAD_REQUEST, "WORKBOOK_UNREADABLE",
            "Không đọc được tệp Excel: tệp hỏng, có mật khẩu hoặc không phải .xlsx.");
    }

    private static SheetText text(Sheet sheet, String name, int columns) throws IOException {
        List<Line> lines = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        try (Stream<Row> rows = sheet.openStream()) {
            rows.takeWhile(row -> row.getRowNum() <= MAX_ROWS).forEach(row -> {
                Map<Integer, String> cells = new TreeMap<>();
                for (int c = 0; c < columns; c++) {
                    Cell cell = row.getOptionalCell(c).orElse(null);
                    if (cell == null) continue;
                    if (cell.getType() == CellType.FORMULA || cell.getType() == CellType.ERROR) {
                        problems.add(where(name, row.getRowNum()) + "ô " + (char) ('A' + c) + row.getRowNum()
                            + " chứa công thức hoặc lỗi. Hãy thay bằng nội dung chữ hoặc số.");
                        cells.put(c, "?");
                        continue;
                    }
                    String value = value(cell);
                    if (!value.isEmpty()) cells.put(c, value);
                }
                lines.add(new Line(row.getRowNum(), cells));
            });
        }
        return new SheetText(lines, problems);
    }

    /** 1E+999999999 is one short cell in the file and a billion digits when written out, so it stays as it is. */
    private static String number(BigDecimal value) {
        BigDecimal plain = value.stripTrailingZeros();
        return Math.abs((long) plain.scale()) > 30 ? plain.toString() : plain.toPlainString();
    }

    private static String value(Cell cell) {
        return switch (cell.getType()) {
            case STRING -> clean(cell.asString().replace("_x000D_", ""));
            case NUMBER -> number(cell.asNumber());
            case BOOLEAN -> Boolean.TRUE.equals(cell.asBoolean()) ? "Đúng" : "Sai";
            default -> "";
        };
    }
}
