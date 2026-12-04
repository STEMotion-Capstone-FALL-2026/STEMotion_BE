package com.stemotion.domain.review.service;

import com.stemotion.domain.review.dto.QaDtos.QaCheck;
import com.stemotion.domain.review.dto.QaDtos.QaFinding;
import com.stemotion.domain.review.dto.QaDtos.QaReport;
import com.stemotion.domain.review.dto.QaDtos.QaSeverity;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A ClipQaService for tests that build FeedbackService by hand and are not about QA. */
public final class ClipQaServiceStubs {

    private ClipQaServiceStubs() {}

    public static QaReport passed(String projectId) {
        return new QaReport(projectId, true, 0, 0,
            List.of(new QaFinding(QaCheck.SCENE_STRUCTURE, QaSeverity.PASS, null, "Tất cả kiểm tra tự động đều đạt.", null)));
    }

    public static ClipQaService passing() {
        ClipQaService qa = mock(ClipQaService.class);
        when(qa.run(anyString())).thenAnswer(i -> passed(i.getArgument(0)));
        when(qa.runOnComposition(anyString())).thenAnswer(i -> passed(i.getArgument(0)));
        return qa;
    }
}
