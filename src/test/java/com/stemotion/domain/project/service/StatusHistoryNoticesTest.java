package com.stemotion.domain.project.service;

import com.stemotion.core.enums.StemEnums.ScriptStatus;
import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.notification.InAppNotice;
import com.stemotion.domain.notification.InAppNotificationService;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.entity.ProjectStatus;
import com.stemotion.domain.project.entity.StatusHistory;
import com.stemotion.domain.project.repository.StatusHistoryRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;

/** Every recorded hand-over announces who must act next. */
class StatusHistoryNoticesTest {
    final InAppNotificationService notices = mock(InAppNotificationService.class);
    final StatusHistoryService service = new StatusHistoryService(mock(StatusHistoryRepository.class));
    final User actor = User.builder().fullName("Writer").build();

    StatusHistoryNoticesTest() {
        ReflectionTestUtils.setField(service, "notices", notices);
        actor.setId("u1");
    }

    ClipProject project(ScriptStatus script, VideoStatus video) {
        ClipProject project = ClipProject.builder().title("Định luật Ôm").scriptStatus(script).videoStatus(video).build();
        project.setId("p1");
        return project;
    }

    InAppNotice announced() {
        var notice = ArgumentCaptor.forClass(InAppNotice.class);
        verify(notices).announce(notice.capture());
        return notice.getValue();
    }

    @Test void submittingAScriptTellsReviewers() {
        service.record(project(ScriptStatus.IN_REVIEW, VideoStatus.NOT_RENDERED), ProjectStatus.DRAFT, actor, "submit");
        assertThat(announced().type()).isEqualTo("SCRIPT_SUBMITTED");
    }

    @Test void aReviewDecisionTellsTheAuthorWithTheReason() {
        service.recordReview(project(ScriptStatus.CHANGE_REQUESTED, VideoStatus.NOT_RENDERED), ProjectStatus.SCRIPT_REVIEW,
            actor, StatusHistory.TargetType.SCRIPT, "v1", StatusHistory.Decision.REJECTED, "Thiếu ví dụ");
        InAppNotice notice = announced();
        assertThat(notice.type()).isEqualTo("SCRIPT_CHANGES_REQUESTED");
        assertThat(notice.body()).isEqualTo("Thiếu ví dụ");
        assertThat(notice.projectId()).isEqualTo("p1");
        assertThat(notice.actorId()).isEqualTo("u1");
    }

    @Test void aWithdrawalTellsEveryone() {
        service.recordWithdrawal(project(ScriptStatus.APPROVED, VideoStatus.WITHDRAWN), ProjectStatus.PUBLISHED, actor, "Sai số liệu");
        assertThat(announced().type()).isEqualTo("PUBLICATION_WITHDRAWN");
    }

    @Test void aMoveNobodyActsOnStaysQuiet() {
        service.record(project(ScriptStatus.DRAFT, VideoStatus.NOT_RENDERED), ProjectStatus.SCRIPT_REVIEW, actor, "back");
        verify(notices, never()).announce(any());
    }

    @Test void historyStillRecordsWithoutTheNotificationService() {
        var bare = new StatusHistoryService(mock(StatusHistoryRepository.class));
        assertThatCode(() -> bare.record(project(ScriptStatus.IN_REVIEW, VideoStatus.NOT_RENDERED), ProjectStatus.DRAFT, actor, "submit"))
            .doesNotThrowAnyException();
    }
}
