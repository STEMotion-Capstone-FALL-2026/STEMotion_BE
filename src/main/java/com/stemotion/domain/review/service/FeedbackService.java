package com.stemotion.domain.review.service;

import com.stemotion.domain.auth.entity.SystemRole;

import com.stemotion.core.enums.StemEnums.FeedbackStatus;
import com.stemotion.core.enums.StemEnums.ScriptStatus;
import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.service.AuthService;
import com.stemotion.domain.production.entity.Clip;
import com.stemotion.domain.production.entity.Composition;
import com.stemotion.domain.production.repository.PublicationRepository;
import com.stemotion.domain.production.service.ClipArtifactService;
import com.stemotion.domain.production.service.CompositionService;
import com.stemotion.domain.production.service.NarrationSync;
import com.stemotion.domain.production.service.RenderService;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.entity.StatusHistory;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.project.service.StatusHistoryService;
import com.stemotion.domain.review.dto.FeedbackDtos.FeedbackRequest;
import com.stemotion.domain.review.dto.FeedbackDtos.FeedbackResponse;
import com.stemotion.domain.review.dto.QaDtos.QaCheck;
import com.stemotion.domain.review.dto.QaDtos.QaFinding;
import com.stemotion.domain.review.dto.QaDtos.QaSeverity;
import com.stemotion.domain.review.entity.FeedbackComment;
import com.stemotion.domain.review.repository.FeedbackCommentRepository;
import com.stemotion.domain.script.dto.ScriptDtos.ScriptResponse;
import com.stemotion.domain.script.entity.Scene;
import com.stemotion.domain.script.entity.ScriptVersion;
import com.stemotion.domain.script.repository.SceneRepository;
import com.stemotion.domain.script.service.ScriptService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Clip QA: timestamped review notes, their replies, and the video approval gate.
 *
 * <p>What a reviewer signs off is either a rendered Clip or, in the web-first flow (FE checklist
 * BE-P0-5), the composition revision shown in the browser player before any MP4 exists. The
 * composition is frozen from submission to decision, and the MP4 rendered after approval draws
 * that same revision.
 */
@Service
@RequiredArgsConstructor
public class FeedbackService {

    private final FeedbackCommentRepository feedbackRepository;
    private final SceneRepository sceneRepository;
    private final ClipProjectRepository projectRepository;
    private final ScriptService scriptService;
    private final AuthService authService;
    private final ClipArtifactService clipArtifactService;
    private final StatusHistoryService statusHistoryService;
    private final CompositionService compositionService;
    private final RenderService renderService;
    /** Pre-publish QA, also the gate of a video approval: an approved clip must be publishable. */
    private final ClipQaService clipQaService;
    private final PublicationRepository publicationRepository;

    @Autowired(required = false)
    private com.stemotion.domain.collab.service.ContributionService contributions;
    @Autowired(required = false)
    private com.stemotion.core.security.WorkspaceAccess workspaceAccess;
    @Autowired(required=false)
    private com.stemotion.domain.stem.StemArtifactService stemArtifacts;
    /** Reviewer != producer (BR-NEW-B); optional only so unit tests can build the service bare. */
    @Autowired(required=false)
    private ReviewIndependenceGuard reviewGuard;


    @Autowired(required=false)
    private com.stemotion.domain.stem.StemService stem;
    @Autowired(required=false)
    private CommentAttachments attachments;

    /**
     * Notes of a project. A status filter applies to the notes themselves; their replies come
     * along. A clipId keeps the notes written on that render plus the unscoped ones.
     */
    @Transactional(readOnly = true)
    public List<FeedbackResponse> findByProject(String projectId, FeedbackStatus status, String clipId) {
        ClipProject project = scriptService.getOrThrow(projectId);
        Map<String, String> currentScenes = currentScenes(project);
        // One query with the people and scene each response shows (DB performance plan 2.7).
        List<FeedbackComment> all = feedbackRepository.findForProjectWithPeople(projectId);
        java.util.Set<String> kept = new java.util.HashSet<>();
        List<FeedbackResponse> result = new ArrayList<>();
        for (FeedbackComment comment : all) {
            if (comment.getParent() != null) continue;
            if (status != null && comment.getStatus() != status) continue;
            if (clipId != null && comment.getClipId() != null && !clipId.equals(comment.getClipId())) continue;
            kept.add(comment.getId());
            result.add(respond(comment, currentScenes));
        }
        for (FeedbackComment comment : all) {
            if (comment.getParent() != null && kept.contains(comment.getParent().getId())) {
                result.add(respond(comment, currentScenes));
            }
        }
        return result;
    }

    /**
     * One page of notes. Pages count notes, not replies: each note on the page comes with all its
     * replies, so a thread is never split across pages.
     */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<FeedbackResponse> findByProject(String projectId, FeedbackStatus status,
            String clipId, com.stemotion.core.web.PageParams paging) {
        Map<String, String> currentScenes = currentScenes(scriptService.getOrThrow(projectId));
        // The page of notes is cut and counted in SQL; their replies come in one more query.
        var roots = feedbackRepository.findRootPage(projectId,
            status == null, status == null ? FeedbackStatus.OPEN : status,
            clipId == null, clipId == null ? NO_CLIP : clipId, paging.pageable());
        List<FeedbackResponse> content = new ArrayList<>();
        roots.getContent().forEach(note -> content.add(respond(note, currentScenes)));
        if (!roots.isEmpty()) {
            feedbackRepository.findRepliesOf(roots.getContent().stream().map(FeedbackComment::getId).toList())
                .forEach(reply -> content.add(respond(reply, currentScenes)));
        }
        return new org.springframework.data.domain.PageImpl<>(content, roots.getPageable(), roots.getTotalElements());
    }

    /**
     * Stand-in for "no clip filter": clip_id is a uuid column, and Postgres casts a bound value to
     * uuid while planning, even on an OR branch that is never taken, so it must be a valid uuid.
     */
    private static final String NO_CLIP = "00000000-0000-0000-0000-000000000000";

    @Transactional(readOnly = true)
    public List<FeedbackResponse> findByProject(String projectId, FeedbackStatus status) {
        return findByProject(projectId, status, null);
    }

    @Transactional(readOnly = true)
    public List<FeedbackResponse> findByScene(String sceneId) {
        List<FeedbackComment> notes = feedbackRepository.findForSceneWithPeople(sceneId);
        if (notes.isEmpty()) return List.of();
        Map<String, String> currentScenes = currentScenes(notes.get(0).getProject());
        return notes.stream().map(note -> respond(note, currentScenes)).toList();
    }

    @Transactional
    public FeedbackResponse create(String projectId, FeedbackRequest request, String authorId) {
        return create(projectId, request, authorId, null);
    }

    @Transactional
    public FeedbackResponse create(String projectId, FeedbackRequest request, String authorId, CommentAttachments.Attachment file) {
        ClipProject project = scriptService.getOrThrow(projectId);
        requireWritable(project);

        Scene scene = null;
        if (request.sceneId() != null) {
            scene = sceneRepository.findById(request.sceneId())
                .orElseThrow(() -> ApiException.notFound("Scene", request.sceneId()));
        }

        if (request.timestampSec() != null && request.timestampSec() < 0) {
            throw ApiException.badRequest("timestampSec cannot be negative");
        }
        if (scene != null && !scene.getScriptVersion().getProject().getId().equals(projectId)) {
            throw ApiException.badRequest("The scene does not belong to this project");
        }
        if (scene == null && request.timestampSec() == null) {
            throw ApiException.badRequest("A comment requires a scene or a timestamp");
        }

        // A pin in the video belongs to the render being watched, when there is one.
        String clipId = scene != null ? null
            : currentClip(project, scriptService.currentVersion(project)).map(Clip::getId).orElse(null);

        FeedbackComment comment = feedbackRepository.save(carrying(file)
            .project(project)
            .scene(scene)
            .author(authService.findUserOrThrow(authorId))
            .timestampSec(request.timestampSec())
            .content(request.content())
            .tag(request.tag())
            .clipId(clipId)
            .status(FeedbackStatus.OPEN)
            .build());

        return respond(comment);
    }

    /** A reply under a note (BE-P1-2); a reply to a reply joins the same thread. */
    @Transactional
    public FeedbackResponse reply(String commentId, String content, String authorId) {
        return reply(commentId, content, authorId, null);
    }

    private static FeedbackComment.FeedbackCommentBuilder carrying(CommentAttachments.Attachment file) {
        var comment = FeedbackComment.builder();
        return file == null ? comment : comment.attachmentName(file.name()).attachmentType(file.type())
            .attachmentSize(file.size()).attachmentKey(file.key());
    }

    /** The attached file of a comment, for a reader the caller has already checked. */
    @Transactional(readOnly = true)
    public CommentAttachments.Attachment attachmentOf(String commentId) {
        FeedbackComment comment = getOrThrow(commentId);
        if (comment.getAttachmentKey() == null) throw ApiException.notFound("Attachment", commentId);
        return new CommentAttachments.Attachment(comment.getAttachmentName(), comment.getAttachmentType(),
            comment.getAttachmentSize(), comment.getAttachmentKey());
    }

    @Transactional
    public FeedbackResponse reply(String commentId, String content, String authorId, CommentAttachments.Attachment file) {
        FeedbackComment parent = getOrThrow(commentId);
        requireWritable(parent.getProject());
        FeedbackComment root = parent.getParent() == null ? parent : parent.getParent();
        FeedbackComment reply = feedbackRepository.save(carrying(file)
            .project(root.getProject())
            .scene(root.getScene())
            .timestampSec(root.getTimestampSec())
            .clipId(root.getClipId())
            .parent(root)
            .author(authService.findUserOrThrow(authorId))
            .content(content.trim())
            .status(FeedbackStatus.OPEN)
            .build());
        return respond(reply);
    }

    @Transactional
    public FeedbackResponse resolve(String commentId, String actorId) {
        FeedbackComment comment = requireNote(commentId);
        comment.setStatus(FeedbackStatus.RESOLVED);
        comment.setResolvedBy(authService.findUserOrThrow(actorId));
        comment.setResolvedAt(java.time.LocalDateTime.now());
        FeedbackComment saved = feedbackRepository.save(comment);
        if (contributions != null) contributions.record(saved.getProject().getId(), actorId, com.stemotion.domain.collab.entity.CollabEnums.ContributionType.NOTE_RESOLVED, saved.getId());
        return respond(saved);
    }

    @Transactional
    public FeedbackResponse resolve(String commentId) {
        FeedbackComment comment = requireNote(commentId);
        comment.setStatus(FeedbackStatus.RESOLVED);
        return respond(feedbackRepository.save(comment));
    }

    @Transactional
    public FeedbackResponse reopen(String commentId) {
        FeedbackComment comment = requireNote(commentId);
        comment.setStatus(FeedbackStatus.OPEN);
        comment.setResolvedBy(null);
        comment.setResolvedAt(null);
        return respond(feedbackRepository.save(comment));
    }

    @Transactional
    public void delete(String commentId, String actorId) {
        FeedbackComment comment = getOrThrow(commentId);
        requireWritable(comment.getProject());
        User actor = authService.findUserOrThrow(actorId);
        boolean author = comment.getAuthor() != null && comment.getAuthor().getId().equals(actorId);
        if (!author && actor.getSystemRole() != SystemRole.ADMIN) {
            throw ApiException.forbidden("Only the author of a note can delete it");
        }
        List<String> files = attachments == null ? List.of() : feedbackRepository.findAttachmentKeys(commentId);
        feedbackRepository.delete(comment);
        // The files go only once the note is really gone.
        if (!files.isEmpty()) {
            if (!org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) files.forEach(attachments::remove);
            else org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override public void afterCommit() { files.forEach(attachments::remove); }
                });
        }
    }

    /**
     * The producer hands the composition to the reviewer without rendering first (BE-P0-5). The
     * composition (revision 1 from the approved script if never edited) is frozen until the
     * reviewer approves it or sends it back.
     */
    @Transactional
    public ScriptResponse submitForVideoReview(String projectId, String producerId) {
        ClipProject project = scriptService.lockOrThrow(projectId);
        scriptService.requireActive(project);
        if (project.getScriptStatus() != ScriptStatus.APPROVED) {
            throw ApiException.badRequest("Only a project with an approved script can be sent for clip review");
        }
        if (project.getVideoStatus() != VideoStatus.NOT_RENDERED && project.getVideoStatus() != VideoStatus.RENDERING) {
            throw ApiException.badRequest("Clip is " + project.getVideoStatus() + "; it is already in review or approved");
        }
        ScriptVersion version = scriptService.currentVersion(project);
        Composition composition = compositionService.ensure(project, version, producerId);
        // The reviewer watches this composition in the web player: without synced narration it
        // has no captions, and its scene lengths are guesses rather than the voice's.
        NarrationSync.requireSynced(compositionService.renderInput(version).scenes());
        // The reviewer could never approve a composition with QA errors. Only the composition is
        // checked: its final MP4 may not exist yet, so nothing about a render blocks the submission.
        requireQaPassed(projectId, false, "Sửa các lỗi này rồi gửi duyệt lại.");
        if(stem!=null)stem.submission(project,version);
        if(stem!=null)stem.checkSubmitVideoReview(project,version,producerId);
        if(stemArtifacts!=null)stemArtifacts.submission(project,producerId);
        var from = project.getPipelineStatus();
        project.setVideoStatus(VideoStatus.IN_QA);
        projectRepository.save(project);
        statusHistoryService.record(project, from, authService.findUserOrThrow(producerId),
            "Gửi duyệt trên web player: composition revision " + composition.getRevision());
        return scriptService.findById(projectId);
    }

    /**
     * Signs off the clip. Refuses while notes on it are still open so a clip cannot reach
     * publishing with unresolved QA findings. Without a rendered Clip of the reviewed revision,
     * the composition revision is what is approved and its MP4 is rendered next.
     */
    @Transactional
    public void approveVideo(String projectId, String reviewerId, String reason) {
        approveVideo(projectId,reviewerId,reason,null);
    }
    @Transactional
    public void approveVideo(String projectId, String reviewerId, String reason, com.stemotion.domain.stem.StemDtos.Assessment assessment) {
        if(stem==null && assessment!=null)throw ApiException.badRequest("STEM is disabled");
        ClipProject project = scriptService.lockOrThrow(projectId);
        scriptService.requireActive(project);
        if (workspaceAccess != null) workspaceAccess.requireReviewerNotAdminBypass(projectId, reviewerId);
        requireIndependentReviewer(project, reviewerId);
        var stemTicket=stem==null?null:stem.prepare(project,scriptService.currentVersion(project),reviewerId,"VIDEO",assessment,reason);
        // A replay of an approval that already went through returns before the snapshot check.
        if(stemTicket!=null && stemTicket.replay())return;
        if(stem!=null)stem.checkVideoReviewFingerprint(project,scriptService.currentVersion(project),reviewerId,"APPROVE_VIDEO",
            assessment==null?null:assessment.expectedFingerprint());

        if (project.getVideoStatus() != VideoStatus.IN_QA) {
            throw ApiException.badRequest(
                "Clip is " + project.getVideoStatus() + "; only a clip in QA can be approved"
            );
        }

        ScriptVersion version = scriptService.currentVersion(project);
        Optional<Clip> clip = currentClip(project, version);
        long openNotes = openNotes(projectId, clip.orElse(null));
        if (openNotes > 0) {
            throw ApiException.badRequest(
                "Resolve the " + openNotes + " open review note(s) before approving the clip"
            );
        }
        requireQaPassed(projectId, clip.isPresent(), "Trả clip về sản xuất để sửa rồi gửi duyệt lại.");

        var artifactReview=stemArtifacts==null?null:stemArtifacts.beforeReview(project);
        var from = project.getPipelineStatus();
        project.setVideoStatus(VideoStatus.APPROVED);
        projectRepository.save(project);
        User reviewer = authService.findUserOrThrow(reviewerId);
        if (clip.isPresent()) {
            statusHistoryService.recordReview(project, from, reviewer,
                StatusHistory.TargetType.CLIP, clip.get().getId(), StatusHistory.Decision.APPROVED, reason);
            if(stem!=null)stem.finish(project,stemTicket);
            if(stemArtifacts!=null)stemArtifacts.afterReview(project,reviewerId,artifactReview,clip.get());
            if (contributions != null) contributions.record(projectId, reviewerId, com.stemotion.domain.collab.entity.CollabEnums.ContributionType.REVIEW_DECIDED, clip.get().getId());
            return;
        }
        Composition composition = compositionService.ensure(project, version, reviewerId);
        statusHistoryService.recordReview(project, from, reviewer, StatusHistory.TargetType.COMPOSITION,
            composition.getId(), StatusHistory.Decision.APPROVED, reason, revisionNote(composition));
        if(stem!=null)stem.finish(project,stemTicket);
        if (contributions != null) contributions.record(projectId, reviewerId, com.stemotion.domain.collab.entity.CollabEnums.ContributionType.REVIEW_DECIDED, composition.getId());
        String approvalSnapshot=stemArtifacts==null?null:stemArtifacts.afterReview(project,reviewerId,artifactReview,null);
        if(stemArtifacts==null)renderService.renderApproved(projectId,reviewerId);
        else renderService.renderApproved(projectId,reviewerId,approvalSnapshot);
    }

    /** Sends the clip, or the composition reviewed in the web player, back to the producer. */
    @Transactional
    public void sendBackToProduction(String projectId, String reviewerId, String note) {
        String reason = ScriptService.requireReason(note);
        ClipProject project = scriptService.lockOrThrow(projectId);
        scriptService.requireActive(project);
        if (workspaceAccess != null) workspaceAccess.requireReviewerNotAdminBypass(projectId, reviewerId);
        requireIndependentReviewer(project, reviewerId);
        if(stem!=null)stem.checkVideoReviewFingerprint(project,scriptService.currentVersion(project),reviewerId,"SEND_BACK");
        VideoStatus status = project.getVideoStatus();
        if (status != VideoStatus.IN_QA && status != VideoStatus.APPROVED) {
            throw ApiException.badRequest(
                "Chỉ trả về sản xuất được clip đang chờ duyệt hoặc đã duyệt nhưng chưa xuất bản");
        }
        if (status == VideoStatus.APPROVED) {
            // The approved render would land on NOT_RENDERED and move the clip straight back to IN_QA.
            if (renderService.hasActiveRender(projectId)) {
                throw new ApiException(HttpStatus.CONFLICT, "RENDER_IN_PROGRESS",
                    "Đang kết xuất MP4; đợi xong rồi trả về.");
            }
            if (publicationRepository.existsByProjectId(projectId)) {
                throw new ApiException(HttpStatus.CONFLICT, "ALREADY_PUBLISHED",
                    "Clip đã có bản xuất bản; không trả về sản xuất được.");
            }
        }
        ScriptVersion version = scriptService.currentVersion(project);
        Optional<Clip> clip = currentClip(project, version);
        var from = project.getPipelineStatus();
        project.setVideoStatus(VideoStatus.NOT_RENDERED);
        projectRepository.save(project);
        User reviewer = authService.findUserOrThrow(reviewerId);
        if (clip.isPresent()) {
            statusHistoryService.recordReview(project, from, reviewer,
                StatusHistory.TargetType.CLIP, clip.get().getId(), StatusHistory.Decision.REJECTED, reason);
        } else {
            Composition composition = compositionService.ensure(project, version, reviewerId);
            statusHistoryService.recordReview(project, from, reviewer, StatusHistory.TargetType.COMPOSITION,
                composition.getId(), StatusHistory.Decision.REJECTED, reason, revisionNote(composition));
        }
        if (contributions != null) contributions.record(projectId, reviewerId, com.stemotion.domain.collab.entity.CollabEnums.ContributionType.REVIEW_DECIDED, version.getId());
    }

    /**
     * An approved clip must be publishable, so every FAIL of the pre-publish QA blocks approval,
     * and a composition with one is not sent for review. {@code nextStep} tells the caller what to do.
     * Without an MP4 of the reviewed revision (approval in the web player) the composition itself
     * is checked: the approval renders it, so the render checks run again when it is published.
     */
    private void requireQaPassed(String projectId, boolean rendered, String nextStep) {
        var report = rendered ? clipQaService.run(projectId) : clipQaService.runOnComposition(projectId);
        List<QaFinding> fails = report.findings().stream()
            .filter(f -> f.severity() == QaSeverity.FAIL)
            .filter(f -> rendered || f.check() != QaCheck.RENDER_FRESHNESS)
            .toList();
        if (fails.isEmpty()) return;
        List<Map<String, Object>> findings = new ArrayList<>();
        for (QaFinding f : fails) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("check", f.check().name());
            m.put("sceneId", f.sceneId());
            m.put("message", f.message());
            m.put("suggestion", f.suggestion());
            findings.add(m);
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("failCount", fails.size());
        details.put("findings", findings);
        throw new ApiException(HttpStatus.BAD_REQUEST, "QA_FAILED",
            "Kiểm tra tự động chưa đạt (%d lỗi). %s".formatted(fails.size(), nextStep),
            details);
    }

    /** The reviewer must not be among those who produced the clip (BR-NEW-B). */
    private void requireIndependentReviewer(ClipProject project, String reviewerId) {
        if (reviewGuard == null) return;
        String requester = currentClip(project, scriptService.currentVersion(project))
            .map(Clip::getRenderJob).map(job -> job.getRequestedBy() == null ? null : job.getRequestedBy().getId())
            .orElse(null);
        reviewGuard.requireIndependentVideoReviewer(project, reviewerId, requester);
    }

    /**
     * The Clip that shows the composition under review: the current render, provided it was made
     * from the current composition revision. A render of an earlier revision does not count.
     */
    private Optional<Clip> currentClip(ClipProject project, ScriptVersion version) {
        if (clipArtifactService == null) return Optional.empty();
        Optional<Clip> clip = clipArtifactService.findCurrent(project, version.getId());
        if (clip.isEmpty()) return clip;
        Integer rendered = clip.get().getRenderJob() == null ? null : clip.get().getRenderJob().getCompositionRevision();
        Integer current = compositionService.renderInput(version).revision();
        return Objects.equals(rendered, current) ? clip : Optional.empty();
    }

    private FeedbackResponse respond(FeedbackComment comment) {
        return respond(comment, comment.getScene() == null ? Map.of() : currentScenes(comment.getProject()));
    }

    private static FeedbackResponse respond(FeedbackComment comment, Map<String, String> currentScenes) {
        return FeedbackResponse.from(comment,
            comment.getScene() == null ? null : currentScenes.get(comment.getScene().lineage()));
    }

    /** Lineage of each scene of the current script version, to the id that scene has there. */
    private Map<String, String> currentScenes(ClipProject project) {
        Map<String, String> byLineage = new java.util.HashMap<>();
        for (Scene scene : scriptService.scenesOf(scriptService.currentVersion(project))) {
            byLineage.put(scene.lineage(), scene.getId());
        }
        return byLineage;
    }

    /**
     * Open notes that block the approval of a clip: those pinned in the current clip and those
     * pinned in the web player, never replies. A note on a scene belongs to the script review,
     * which the script approval closed; it is shown there and does not hold the clip back.
     */
    private long openNotes(String projectId, Clip clip) {
        long unscoped = feedbackRepository.countByProjectIdAndStatusAndParentIsNullAndClipIdIsNullAndSceneIsNull(
            projectId, FeedbackStatus.OPEN);
        return clip == null ? unscoped : unscoped
            + feedbackRepository.countByProjectIdAndStatusAndParentIsNullAndClipId(projectId, FeedbackStatus.OPEN, clip.getId());
    }

    static String revisionNote(Composition composition) {
        return "compositionRevision=" + composition.getRevision();
    }

    /** BR-NEW-D: notes are not written, resolved or deleted in an INACTIVE or ARCHIVED workspace. */
    private void requireWritable(ClipProject project) {
        if (scriptService != null) {
            scriptService.requireWritableWorkspace(project);
        }
    }

    private FeedbackComment requireNote(String commentId) {
        FeedbackComment comment = getOrThrow(commentId);
        requireWritable(comment.getProject());
        if (comment.getParent() != null) {
            throw ApiException.badRequest("A reply is not resolved on its own; resolve the note it answers");
        }
        return comment;
    }

    private FeedbackComment getOrThrow(String commentId) {
        return feedbackRepository.findById(commentId)
            .orElseThrow(() -> ApiException.notFound("FeedbackComment", commentId));
    }
}
