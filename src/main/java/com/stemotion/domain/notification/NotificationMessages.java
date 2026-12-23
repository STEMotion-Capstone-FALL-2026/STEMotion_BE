package com.stemotion.domain.notification;

import com.stemotion.domain.project.entity.ProjectStatus;
import com.stemotion.domain.project.entity.StatusHistory.Decision;
import com.stemotion.domain.project.entity.StatusHistory.TargetType;

import java.util.Optional;
import java.util.Set;

import static com.stemotion.domain.workspace.entity.WorkspaceRole.PRODUCER;
import static com.stemotion.domain.workspace.entity.WorkspaceRole.REVIEWER;
import static com.stemotion.domain.workspace.entity.WorkspaceRole.WRITER;

/** What each workflow event tells whom. Texts are Vietnamese: they are shown as they are. */
public final class NotificationMessages {
    private NotificationMessages() {}

    /** A pipeline move; only the moves that hand work to someone are announced. */
    public static Optional<InAppNotice> transition(String projectId, String actorId, String title, ProjectStatus to) {
        return Optional.ofNullable(switch (to) {
            case SCRIPT_REVIEW -> new InAppNotice(projectId, actorId, "SCRIPT_SUBMITTED",
                "Kịch bản «" + title + "» đang chờ duyệt", "Mở Reviewer Studio để duyệt kịch bản.", Set.of(REVIEWER));
            case CLIP_REVIEW -> new InAppNotice(projectId, actorId, "CLIP_SUBMITTED",
                "Video «" + title + "» đang chờ duyệt", "Mở Reviewer Studio để xem và duyệt video.", Set.of(REVIEWER));
            case ARCHIVED -> new InAppNotice(projectId, actorId, "PROJECT_ARCHIVED",
                "Dự án «" + title + "» đã được lưu trữ", null, Set.of());
            default -> null;
        });
    }

    public static InAppNotice review(String projectId, String reviewerId, String title, TargetType target,
                                     Decision decision, String reason) {
        boolean approved = decision == Decision.APPROVED;
        if (target == TargetType.SCRIPT) {
            return approved
                ? new InAppNotice(projectId, reviewerId, "SCRIPT_APPROVED", "Kịch bản «" + title + "» đã được duyệt",
                    "Có thể bắt đầu sản xuất video.", Set.of(WRITER, PRODUCER))
                : new InAppNotice(projectId, reviewerId, "SCRIPT_CHANGES_REQUESTED", "Kịch bản «" + title + "» cần chỉnh sửa",
                    reasonOr(reason, "Xem góp ý của người duyệt trong Writer Studio."), Set.of(WRITER));
        }
        return approved
            ? new InAppNotice(projectId, reviewerId, "CLIP_APPROVED", "Video «" + title + "» đã được duyệt",
                "Có thể đăng video.", Set.of(PRODUCER, WRITER))
            : new InAppNotice(projectId, reviewerId, "CLIP_CHANGES_REQUESTED", "Video «" + title + "» cần chỉnh sửa",
                reasonOr(reason, "Xem góp ý của người duyệt trong Producer Studio."), Set.of(PRODUCER));
    }

    /** No actor: the producer who asked for the render hears about it too. */
    public static InAppNotice renderCompleted(String projectId, String title, boolean approved) {
        return new InAppNotice(projectId, null, "RENDER_COMPLETED", "Video «" + title + "» đã kết xuất xong",
            approved ? "Có thể xuất bản video." : "Video đang chờ người duyệt.", Set.of(PRODUCER));
    }

    public static InAppNotice renderFailed(String projectId, String title, String error) {
        return new InAppNotice(projectId, null, "RENDER_FAILED", "Kết xuất video «" + title + "» thất bại",
            reasonOr(error, "Máy kết xuất không trả về lý do.") + " Mở Producer Studio và bấm Kết xuất lại.", Set.of(PRODUCER));
    }

    public static InAppNotice published(String projectId, String actorId, String title) {
        return new InAppNotice(projectId, actorId, "VIDEO_PUBLISHED", "Video «" + title + "» đã được đăng", null, Set.of());
    }

    public static InAppNotice withdrawn(String projectId, String actorId, String title, String reason) {
        return new InAppNotice(projectId, actorId, "PUBLICATION_WITHDRAWN", "Video «" + title + "» đã bị gỡ",
            reasonOr(reason, null), Set.of());
    }

    private static String reasonOr(String reason, String fallback) {
        return reason == null || reason.isBlank() ? fallback : reason.strip();
    }
}
