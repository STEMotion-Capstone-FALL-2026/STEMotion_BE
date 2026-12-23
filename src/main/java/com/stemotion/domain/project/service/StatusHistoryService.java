package com.stemotion.domain.project.service;

import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.entity.ProjectStatus;
import com.stemotion.domain.project.entity.StatusHistory;
import com.stemotion.domain.project.repository.StatusHistoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Audit trail of pipeline transitions, plus the transition table that decides
 * which moves are legal.
 *
 * <p>The pipeline state is derived from the project's script and video status,
 * so this service records what actually happened rather than owning the state.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StatusHistoryService {

    private final StatusHistoryRepository statusHistoryRepository;
    /** Tells the next person in line; absent in slice tests, where history is recorded all the same. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.stemotion.domain.notification.InAppNotificationService notices;

    private void announce(com.stemotion.domain.notification.InAppNotice notice) {
        if (notices != null) notices.announce(notice);
    }

    @Transactional(readOnly = true)
    public List<StatusHistory> findByProject(String projectId) {
        return statusHistoryRepository.findByProjectIdOrderByCreatedAtDesc(projectId);
    }

    /** When the script was sent for review, oldest first. */
    @Transactional(readOnly = true)
    public List<java.time.LocalDateTime> scriptSubmissions(String projectId) {
        return statusHistoryRepository.findTimesOfEvent(projectId,
            StatusHistory.EventType.PIPELINE_TRANSITION, ProjectStatus.SCRIPT_REVIEW);
    }

    /**
     * Rejects a move that is not an edge of the lifecycle described in the
     * proposal: Draft → Script Review → Approved → In Production → Clip Review
     * → Published, with a return path from Script Review back to Draft. Published → Withdrawn
     * (BR-NEW-E) is final: nothing leaves Withdrawn but archiving.
     */
    public void validateTransition(ProjectStatus current, ProjectStatus target) {
        boolean valid = switch (target) {
            case DRAFT -> current == ProjectStatus.SCRIPT_REVIEW || current == ProjectStatus.DRAFT;
            case SCRIPT_REVIEW -> current == ProjectStatus.DRAFT;
            case APPROVED -> current == ProjectStatus.SCRIPT_REVIEW;
            case IN_PRODUCTION -> current == ProjectStatus.APPROVED || current == ProjectStatus.CLIP_REVIEW;
            case CLIP_REVIEW -> current == ProjectStatus.IN_PRODUCTION;
            case PUBLISHED -> current == ProjectStatus.CLIP_REVIEW;
            case ARCHIVED -> true;
            case WITHDRAWN -> current == ProjectStatus.PUBLISHED;
        };

        if (!valid) {
            throw ApiException.badRequest(
                "Invalid state transition: %s -> %s".formatted(current, target)
            );
        }
    }

    /** Records a transition that has already been applied to the project. */
    @Transactional
    public void record(ClipProject project, ProjectStatus from, User changedBy, String note) {
        ProjectStatus to = project.getPipelineStatus();
        statusHistoryRepository.save(StatusHistory.builder()
            .eventType(StatusHistory.EventType.PIPELINE_TRANSITION)
            .targetType(StatusHistory.TargetType.PROJECT)
            .targetId(project.getId())
            .project(project)
            .fromStatus(from)
            .toStatus(to)
            .note(note)
            .changedBy(changedBy)
            .build());

        log.info("Project [{}] moved {} -> {} by [{}]", project.getId(), from, to, changedBy.getId());
        com.stemotion.domain.notification.NotificationMessages
            .transition(project.getId(), changedBy.getId(), project.getTitle(), to).ifPresent(this::announce);
    }

    /**
     * BR-NEW-E: the withdrawal of a published clip, a PIPELINE_TRANSITION PUBLISHED -> WITHDRAWN
     * whose reason is kept in the reason column (decision e of P0). The target is always WITHDRAWN,
     * also for an archived project, whose pipeline status stays ARCHIVED.
     */
    @Transactional
    public void recordWithdrawal(ClipProject project, ProjectStatus from, User actor, String reason) {
        validateTransition(from, ProjectStatus.WITHDRAWN);
        statusHistoryRepository.save(StatusHistory.builder()
            .eventType(StatusHistory.EventType.PIPELINE_TRANSITION)
            .targetType(StatusHistory.TargetType.PROJECT)
            .targetId(project.getId())
            .project(project)
            .fromStatus(from)
            .toStatus(ProjectStatus.WITHDRAWN)
            .reason(reason)
            .note(Boolean.TRUE.equals(project.getArchived()) ? "Publication withdrawn (project archived)" : "Publication withdrawn")
            .changedBy(actor)
            .build());
        log.info("Project [{}] withdrawn by [{}]", project.getId(), actor.getId());
        announce(com.stemotion.domain.notification.NotificationMessages
            .withdrawn(project.getId(), actor.getId(), project.getTitle(), reason));
    }

    /** A review is an event even if the aggregate pipeline state stays unchanged. */
    @Transactional
    public void recordReview(ClipProject project, ProjectStatus from, User reviewer,
            StatusHistory.TargetType targetType, String targetId,
            StatusHistory.Decision decision, String reason) {
        recordReview(project, from, reviewer, targetType, targetId, decision, reason, null);
    }

    /** As above, with a note about the target (e.g. the composition revision that was reviewed). */
    @Transactional
    public void recordReview(ClipProject project, ProjectStatus from, User reviewer,
            StatusHistory.TargetType targetType, String targetId,
            StatusHistory.Decision decision, String reason, String note) {
        if (targetType == StatusHistory.TargetType.PROJECT || targetId == null || decision == null) {
            throw ApiException.badRequest("Review requires a script version or Clip target and decision");
        }
        statusHistoryRepository.save(StatusHistory.builder()
            .project(project).fromStatus(from).toStatus(project.getPipelineStatus())
            .changedBy(reviewer).eventType(StatusHistory.EventType.REVIEW_DECISION)
            .targetType(targetType).targetId(targetId).decision(decision).reason(reason).note(note)
            .build());
        announce(com.stemotion.domain.notification.NotificationMessages
            .review(project.getId(), reviewer.getId(), project.getTitle(), targetType, decision, reason));
    }
}
