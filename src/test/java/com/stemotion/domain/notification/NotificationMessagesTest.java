package com.stemotion.domain.notification;

import com.stemotion.domain.project.entity.ProjectStatus;
import com.stemotion.domain.project.entity.StatusHistory.Decision;
import com.stemotion.domain.project.entity.StatusHistory.TargetType;
import com.stemotion.domain.workspace.entity.WorkspaceRole;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationMessagesTest {

    @Test void aSubmittedScriptGoesToReviewers() {
        var notice = NotificationMessages.transition("p1", "u1", "Định luật Ôm", ProjectStatus.SCRIPT_REVIEW).orElseThrow();
        assertThat(notice.type()).isEqualTo("SCRIPT_SUBMITTED");
        assertThat(notice.title()).contains("Định luật Ôm");
        assertThat(notice.roles()).containsExactly(WorkspaceRole.REVIEWER);
        assertThat(notice.actorId()).isEqualTo("u1");
    }

    @Test void aSubmittedClipGoesToReviewers() {
        var notice = NotificationMessages.transition("p1", "u1", "Ôm", ProjectStatus.CLIP_REVIEW).orElseThrow();
        assertThat(notice.type()).isEqualTo("CLIP_SUBMITTED");
        assertThat(notice.roles()).containsExactly(WorkspaceRole.REVIEWER);
    }

    @Test void movesNobodyActsOnAnnounceNothing() {
        assertThat(NotificationMessages.transition("p1", "u1", "Ôm", ProjectStatus.DRAFT)).isEmpty();
        assertThat(NotificationMessages.transition("p1", "u1", "Ôm", ProjectStatus.IN_PRODUCTION)).isEmpty();
    }

    @Test void aScriptDecisionGoesToTheWriterWithTheReason() {
        var approved = NotificationMessages.review("p1", "r1", "Ôm", TargetType.SCRIPT, Decision.APPROVED, null);
        assertThat(approved.type()).isEqualTo("SCRIPT_APPROVED");
        assertThat(approved.roles()).isEqualTo(Set.of(WorkspaceRole.WRITER, WorkspaceRole.PRODUCER));

        var rejected = NotificationMessages.review("p1", "r1", "Ôm", TargetType.SCRIPT, Decision.REJECTED, "Thiếu ví dụ");
        assertThat(rejected.type()).isEqualTo("SCRIPT_CHANGES_REQUESTED");
        assertThat(rejected.roles()).containsExactly(WorkspaceRole.WRITER);
        assertThat(rejected.body()).contains("Thiếu ví dụ");
    }

    @Test void aClipDecisionGoesToTheProducer() {
        var composition = NotificationMessages.review("p1", "r1", "Ôm", TargetType.COMPOSITION, Decision.REJECTED, "Sai phụ đề");
        assertThat(composition.type()).isEqualTo("CLIP_CHANGES_REQUESTED");
        assertThat(composition.roles()).containsExactly(WorkspaceRole.PRODUCER);
        var clip = NotificationMessages.review("p1", "r1", "Ôm", TargetType.CLIP, Decision.APPROVED, null);
        assertThat(clip.type()).isEqualTo("CLIP_APPROVED");
        assertThat(clip.roles()).contains(WorkspaceRole.PRODUCER);
    }

    @Test void renderOutcomesGoToProducersAndNameNoActor() {
        assertThat(NotificationMessages.renderCompleted("p1", "Ôm", true).body()).contains("xuất bản");
        var done = NotificationMessages.renderCompleted("p1", "Ôm", false);
        assertThat(done.body()).contains("chờ người duyệt");
        assertThat(done.type()).isEqualTo("RENDER_COMPLETED");
        assertThat(done.actorId()).as("the requester hears about it too").isNull();
        assertThat(done.roles()).containsExactly(WorkspaceRole.PRODUCER);
        var failed = NotificationMessages.renderFailed("p1", "Ôm", "TTS timeout");
        assertThat(failed.type()).isEqualTo("RENDER_FAILED");
        assertThat(failed.body()).contains("TTS timeout");
    }

    @Test void publishingAndWithdrawalReachEveryone() {
        assertThat(NotificationMessages.published("p1", "u1", "Ôm").roles()).isEmpty();
        var withdrawn = NotificationMessages.withdrawn("p1", "u1", "Ôm", "Sai kiến thức");
        assertThat(withdrawn.roles()).isEmpty();
        assertThat(withdrawn.body()).contains("Sai kiến thức");
    }
}
