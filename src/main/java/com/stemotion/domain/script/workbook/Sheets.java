package com.stemotion.domain.script.workbook;

import org.dhatim.fastexcel.Worksheet;

import java.util.List;

/** The look the two sheets share. */
final class Sheets {

    private Sheets() {}

    static void header(Worksheet ws, int row, int from, int to) {
        ws.range(row, from, row, to).style().bold().fontColor("FFFFFF").fillColor("1E40AF").wrapText(true).verticalAlignment("center").set();
    }

    /** A drop-down for a column; an answer outside the list is refused by Excel itself. */
    static void choice(Worksheet ws, int from, int to, int column, List<String> answers) {
        ws.range(from, column, to, column).validateWithListByFormula("\"" + String.join(",", answers) + "\"")
            .allowBlank(true).showErrorMessage(true).errorTitle("Chưa đúng").error("Hãy chọn một mục trong danh sách.");
    }
}
