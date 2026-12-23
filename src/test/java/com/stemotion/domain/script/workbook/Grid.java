package com.stemotion.domain.script.workbook;

import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.dhatim.fastexcel.reader.ReadableWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** A workbook a test can edit as a person would: cells by sheet, row (from 1) and column letter. */
public final class Grid {

    private final Map<String, TreeMap<Integer, TreeMap<Integer, Object>>> sheets = new LinkedHashMap<>();
    private final List<String[]> formulas = new ArrayList<>();

    public static Grid of(byte[] xlsx) throws Exception {
        var grid = new Grid();
        try (var workbook = new ReadableWorkbook(new ByteArrayInputStream(xlsx))) {
            for (var sheet : workbook.getSheets().toList()) {
                var rows = new TreeMap<Integer, TreeMap<Integer, Object>>();
                for (var row : sheet.read()) {
                    var cells = new TreeMap<Integer, Object>();
                    row.stream().filter(java.util.Objects::nonNull).filter(cell -> cell.getValue() != null).forEach(cell -> cells.put(cell.getColumnIndex(), cell.getValue()));
                    rows.put(row.getRowNum(), cells);
                }
                grid.sheets.put(sheet.getName(), rows);
            }
        }
        return grid;
    }

    public String get(String sheet, int row, char column) {
        Object value = sheets.get(sheet).getOrDefault(row, new TreeMap<>()).get(column - 'A');
        return value == null ? "" : value.toString();
    }

    public Grid set(String sheet, int row, char column, Object value) {
        sheets.get(sheet).computeIfAbsent(row, r -> new TreeMap<>()).put(column - 'A', value);
        return this;
    }

    public Grid formula(String sheet, int row, char column, String formula) {
        formulas.add(new String[] {sheet, String.valueOf(row), String.valueOf(column), formula});
        return this;
    }

    /** The row whose first cell starts with a text. */
    public int row(String sheet, String first) {
        return sheets.get(sheet).entrySet().stream().filter(r -> String.valueOf(r.getValue().get(0)).startsWith(first)).findFirst().orElseThrow().getKey();
    }

    public Grid remove(String sheet) {
        sheets.remove(sheet);
        return this;
    }

    public Grid swap(String sheet, int a, int b) {
        var rows = sheets.get(sheet);
        var first = rows.get(a);
        rows.put(a, rows.get(b));
        rows.put(b, first);
        return this;
    }

    public Grid clear(String sheet, int row) {
        sheets.get(sheet).remove(row);
        return this;
    }

    public byte[] bytes() throws Exception {
        var out = new ByteArrayOutputStream();
        try (var workbook = new Workbook(out, "test", "1.0")) {
            for (var sheet : sheets.entrySet()) {
                Worksheet ws = workbook.newWorksheet(sheet.getKey());
                sheet.getValue().forEach((row, cells) -> cells.forEach((column, value) -> {
                    if (value instanceof Number number) ws.value(row - 1, column, number);
                    else ws.value(row - 1, column, value.toString());
                }));
                for (String[] f : formulas) if (f[0].equals(sheet.getKey())) ws.formula(Integer.parseInt(f[1]) - 1, f[2].charAt(0) - 'A', f[3]);
            }
        }
        return out.toByteArray();
    }
}
