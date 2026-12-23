package com.stemotion.domain.curriculum;

import com.stemotion.core.enums.StemEnums.StemSubject;

/**
 * One learning requirement ("yêu cầu cần đạt") of the 2018 general education programme, word for word
 * as printed, with where it is printed.
 *
 * @param code     programme and grade, page, position on the page: {@code KHTN8.49.8}
 * @param section  headings above the requirement
 * @param topic    the "Nội dung" cell beside it
 * @param citation what to show next to the text: document, programme and page
 */
public record CurriculumOutcome(String code, String programme, StemSubject subject, int grade, int page,
                                String section, String topic, String text, String citation) {

    /** Stored in {@code clip_projects.grade_level}. */
    public String gradeLevel() {
        return "Lớp " + grade;
    }
}
