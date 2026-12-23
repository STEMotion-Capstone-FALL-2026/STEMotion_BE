package com.stemotion.domain.script.service;

import com.stemotion.domain.workspace.entity.WorkspaceRole;

import com.stemotion.core.enums.StemEnums.ScriptStatus;
import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.service.AuthService;
import com.stemotion.domain.curriculum.CurriculumCatalog;
import com.stemotion.domain.curriculum.CurriculumOutcome;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.entity.ProjectStatus;
import com.stemotion.domain.project.service.StatusHistoryService;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.script.dto.SceneDtos.SceneRequest;
import com.stemotion.domain.script.dto.SceneDtos.SceneResponse;
import com.stemotion.domain.script.dto.ScriptDtos.CreateScriptRequest;
import com.stemotion.domain.script.dto.ScriptDtos.ReviewDecisionRequest;
import com.stemotion.domain.script.dto.ScriptDtos.ScriptResponse;
import com.stemotion.domain.script.dto.ScriptDtos.ScriptSummaryResponse;
import com.stemotion.domain.script.dto.ScriptDtos.ScriptVersionResponse;
import com.stemotion.domain.script.dto.ScriptDtos.UpdateScriptRequest;
import com.stemotion.domain.script.dto.ScriptDtos.SceneChange;
import com.stemotion.domain.script.dto.ScriptDtos.SceneNote;
import com.stemotion.domain.script.dto.ScriptDtos.VersionDiffResponse;
import com.stemotion.domain.script.entity.Scene;
import com.stemotion.domain.script.entity.ScriptVersion;
import com.stemotion.domain.script.mapper.SceneMapper;
import com.stemotion.domain.script.repository.SceneRepository;
import com.stemotion.domain.script.repository.ScriptVersionRepository;
import com.stemotion.domain.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

/**
 * Owns the editorial half of the pipeline: Draft → In review → Approved,
 * with a change-request loop back to Draft. Each resubmission produces a new
 * ScriptVersion so reviewers can compare iterations.
 */
@Service
@RequiredArgsConstructor
@lombok.extern.slf4j.Slf4j
public class ScriptService {
    @Value("${app.draft.require-base-revision:false}")
    private boolean requireBaseRevision;

    private final ClipProjectRepository projectRepository;
    private final ScriptVersionRepository versionRepository;
    private final SceneRepository sceneRepository;
    private final SceneMapper sceneMapper;
    private final AuthService authService;
    private final WorkspaceService workspaceService;
    private final StatusHistoryService statusHistoryService;
    private final com.stemotion.core.security.WorkspaceAccess workspaceAccess;
    private final CurriculumCatalog curriculum;

    /** Read-only lookup of the production theme; optional so unit tests can build the service bare. */
    @Autowired(required = false)
    private com.stemotion.domain.production.repository.CompositionRepository compositionRepository;

    @Autowired(required=false)
    private com.stemotion.domain.stem.StemService stem;

    /** Collaboration (V28); optional so unit tests can build the service bare. */
    @Autowired(required = false)
    private com.stemotion.domain.collab.service.EditLeaseService editLeases;
    @Autowired(required = false)
    private com.stemotion.domain.collab.service.ContributionService contributions;
    @Autowired(required = false)
    private com.stemotion.domain.collab.service.ProjectTeamRules teamRules;
    /** Reviewer != author (BR-NEW-B); optional only so unit tests can build the service bare. */
    @Autowired(required = false)
    private com.stemotion.domain.review.service.ReviewIndependenceGuard reviewGuard;

    private static String currentUserId() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName()) ? null : auth.getName();
    }

    // ---------------------------------------------------------------- queries

    @Transactional(readOnly = true)
    public List<ScriptSummaryResponse> findByWorkspace(String workspaceId) {
        workspaceService.getOrThrow(workspaceId);
        return projectRepository.findSummariesByWorkspace(workspaceId).stream().map(ScriptService::toSummary).toList();
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<ScriptSummaryResponse> findByWorkspace(String workspaceId,
            com.stemotion.core.web.PageParams paging) {
        workspaceService.getOrThrow(workspaceId);
        return projectRepository.findSummariesByWorkspace(workspaceId, paging.pageable()).map(ScriptService::toSummary);
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<ScriptSummaryResponse> findByOwner(String ownerId,
            com.stemotion.core.web.PageParams paging) {
        return projectRepository.findSummariesByOwner(ownerId, workspaceAccess.isAdmin(ownerId),
                com.stemotion.core.enums.StemEnums.MemberStatus.ACTIVE, paging.pageable())
            .map(ScriptService::toSummary);
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<ScriptSummaryResponse> findReviewQueue(String userId,
            com.stemotion.core.web.PageParams paging) {
        return projectRepository.findReviewQueueSummaries(userId, workspaceAccess.isAdmin(userId), ScriptStatus.IN_REVIEW,
                com.stemotion.core.enums.StemEnums.MemberStatus.ACTIVE, WorkspaceRole.REVIEWER,
                paging.pageable())
            .map(ScriptService::toSummary);
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<ScriptVersionResponse> findVersions(String projectId,
            com.stemotion.core.web.PageParams paging) {
        getOrThrow(projectId);
        var submissions = statusHistoryService.scriptSubmissions(projectId);
        return versionRepository.findHistoryWithAuthor(projectId, paging.pageable())
            .map(version -> toVersionResponse(version, submissions));
    }

    @Transactional(readOnly = true)
    public List<ScriptSummaryResponse> findByOwner(String ownerId) {
        // Leaving a workspace removes access to all of its projects, own ones included.
        return projectRepository.findSummariesByOwner(ownerId, workspaceAccess.isAdmin(ownerId),
                com.stemotion.core.enums.StemEnums.MemberStatus.ACTIVE)
            .stream().map(ScriptService::toSummary).toList();
    }

    /**
     * The reviewer queue: scripts awaiting a decision in the workspaces where
     * the user is a reviewer. Workspaces where they only write are left out,
     * since they could not decide on those scripts anyway.
     */
    @Transactional(readOnly = true)
    public List<ScriptSummaryResponse> findReviewQueue(String userId) {
        return projectRepository.findReviewQueueSummaries(userId, workspaceAccess.isAdmin(userId), ScriptStatus.IN_REVIEW,
                com.stemotion.core.enums.StemEnums.MemberStatus.ACTIVE, WorkspaceRole.REVIEWER)
            .stream().map(ScriptService::toSummary).toList();
    }

    @Transactional(readOnly = true)
    public ScriptResponse findById(String projectId) {
        ClipProject project = getOrThrow(projectId);
        ScriptVersion current = currentVersion(project);
        return toResponse(project, current, scenesOf(current));
    }

    @Transactional(readOnly = true)
    public List<ScriptVersionResponse> findVersions(String projectId) {
        getOrThrow(projectId);
        var submissions = statusHistoryService.scriptSubmissions(projectId);
        return versionRepository.findHistoryWithAuthor(projectId)
            .stream()
            .map(version -> toVersionResponse(version, submissions))
            .toList();
    }

    @Transactional(readOnly = true)
    public VersionDiffResponse diffVersions(String projectId, String leftVersionId, String rightVersionId) {
        getOrThrow(projectId);
        ScriptVersion left = versionOrThrow(leftVersionId, projectId);
        ScriptVersion right = versionOrThrow(rightVersionId, projectId);
        List<Scene> before = scenesOf(left);
        var submissions = statusHistoryService.scriptSubmissions(projectId);
        return new VersionDiffResponse(
            toVersionResponse(left, submissions),
            toVersionResponse(right, submissions),
            sceneNotes(left, before),
            sceneChanges(before, scenesOf(right))
        );
    }

    /** The scenes that differ between two lists, paired by {@link Scene#lineage()}. */
    public List<SceneChange> sceneChanges(List<Scene> before, List<Scene> after) {
        return VersionChanges.between(before, after).stream()
            .map(c -> new SceneChange(
                c.beforeNo(), c.before() == null ? null : sceneMapper.toResponse(c.before()),
                c.afterNo(), c.after() == null ? null : sceneMapper.toResponse(c.after()),
                c.moved()))
            .toList();
    }

    private List<SceneNote> sceneNotes(ScriptVersion version, List<Scene> scenes) {
        java.util.Map<String, Integer> positions = new java.util.HashMap<>();
        for (int i = 0; i < scenes.size(); i++) positions.put(scenes.get(i).getId(), i + 1);
        return sceneRepository.findNotesByVersionId(version.getId()).stream()
            .map(row -> new SceneNote(positions.get((String) row[0]), (String) row[1]))
            .sorted(java.util.Comparator.comparing(SceneNote::sceneNo))
            .toList();
    }

    // --------------------------------------------------------------- commands

    @Transactional
    public ScriptResponse create(String workspaceId, CreateScriptRequest request, String currentUserId) {
        CurriculumOutcome outcome = curriculum.require(request.curriculumCode());
        User author = authService.findUserOrThrow(currentUserId);

        ClipProject project = ClipProject.builder()
            .title(request.title())
            .curriculumCode(outcome.code())
            .subject(outcome.subject())
            .gradeLevel(outcome.gradeLevel())
            .fps(request.fps() == null ? 30 : request.fps())
            .scriptStatus(ScriptStatus.DRAFT)
            .videoStatus(VideoStatus.NOT_RENDERED)
            .owner(author)
            .workspace(workspaceService.lockWritable(workspaceId))
            .build();
        project = projectRepository.save(project);

        ScriptVersion version = versionRepository.save(ScriptVersion.builder()
            .versionNo(1)
            .title(request.title())
            .status(ScriptStatus.DRAFT)
            .isCurrent(true)
            .project(project)
            .createdBy(author)
            .build());

        List<Scene> scenes = replaceScenes(version, request.scenes());
        applyTotalDuration(project, scenes);

        return toResponse(project, version, scenes);
    }

    /**
     * Saves the working draft in place. An approved script is frozen: editing it
     * would invalidate the review, so callers must submit a new version instead.
     */
    @Transactional
    public ScriptResponse updateDraft(String projectId, UpdateScriptRequest request) {
        if (request.baseRevision() == null) {
            var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
            log.warn("Draft save without baseRevision project={} actor={}", projectId, auth == null ? "unknown" : auth.getName());
            if (requireBaseRevision) throw ApiException.badRequest("baseRevision is required to save a draft");
        }
        // Project before script version: the lock order shared with submit and the decisions.
        ClipProject project = lockOrThrow(projectId);
        requireActive(project);
        if (project.getScriptStatus() != ScriptStatus.DRAFT
            && project.getScriptStatus() != ScriptStatus.CHANGE_REQUESTED) {
            throw ApiException.badRequest(
                "Only a draft or returned script can be edited; submitted versions are immutable"
            );
        }
        if (editLeases != null) editLeases.requireWritable(
            com.stemotion.domain.collab.entity.CollabEnums.LeaseResource.SCRIPT_DRAFT, projectId, currentUserId());
        // Locked and checked before anything changes, so a stale save leaves the draft as it is.
        ScriptVersion current = lockCurrentVersion(project);
        int revision = draftRevisionOf(current);
        if (request.baseRevision() != null && request.baseRevision() != revision) {
            throw staleDraft(revision, request.baseRevision(), "save");
        }
        requireCurriculumKept(project, request);
        current.setDraftRevision(revision + 1);

        if (request.title() != null) {
            project.setTitle(request.title());
        }
        if (request.subject() != null) {
            project.setSubject(request.subject());
        }
        if (request.gradeLevel() != null) {
            project.setGradeLevel(request.gradeLevel());
        }
        if (request.fps() != null) {
            project.setFps(request.fps());
        }

        if (request.title() != null) {
            current.setTitle(request.title());
        }
        if (request.summary() != null) {
            current.setSummary(request.summary());
        }

        List<Scene> scenes = request.scenes() == null
            ? scenesOf(current)
            : replaceScenes(current, request.scenes());

        versionRepository.save(current);
        if(stem!=null)stem.onScriptMutation(current.getId());
        applyTotalDuration(project, scenes);

        return toResponse(project, current, scenes);
    }

    /** Subject and grade come from the curriculum requirement, so a save cannot move them away from it. */
    private static void requireCurriculumKept(ClipProject project, UpdateScriptRequest request) {
        if (project.getCurriculumCode() == null) return;
        if ((request.subject() != null && request.subject() != project.getSubject())
            || (request.gradeLevel() != null && !request.gradeLevel().equals(project.getGradeLevel()))) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "CURRICULUM_LOCKED",
                "Subject and grade are set by the project's curriculum requirement " + project.getCurriculumCode());
        }
    }

    /** Writer hands the draft to the reviewer queue. */
    /**
     * Scene durations measured from TTS audio, written to an editable draft (BE-P0-2).
     * {@code measuredRevision} is the draft revision whose narration was measured. Measuring takes
     * seconds to minutes; if the draft was saved meanwhile the durations belong to old text, so
     * they are refused (409) under the same row lock that writes them. Version identity is also
     * checked because a replacement version starts its own revision counter.
     */
    @Transactional
    public ScriptResponse applyMeasuredDurations(String projectId, String measuredVersionId, java.util.Map<String, Integer> framesBySceneId,
                                                 int measuredRevision) {
        ClipProject project = lockOrThrow(projectId);
        requireActive(project);
        if (project.getScriptStatus() != ScriptStatus.DRAFT
            && project.getScriptStatus() != ScriptStatus.CHANGE_REQUESTED) {
            throw ApiException.badRequest("Only a draft or returned script can be edited; submitted versions are immutable");
        }
        ScriptVersion current = lockVersionForMeasurement(project);
        int revision = draftRevisionOf(current);
        requireMeasuredVersion(SCRIPT_DRAFT, current, measuredVersionId, revision, measuredRevision);
        if (current.getStatus() != ScriptStatus.DRAFT && current.getStatus() != ScriptStatus.CHANGE_REQUESTED) {
            throw ApiException.conflict("The script entered review while measuring audio; reload before syncing");
        }
        if (revision != measuredRevision) {
            throw staleDraft(revision, measuredRevision, "sync");
        }
        // Measured durations change the draft, so an editor still on the old revision must reload.
        current.setDraftRevision(revision + 1);
        versionRepository.save(current);
        List<Scene> scenes = sceneRepository.findForUpdateByScriptVersionId(current.getId());
        for (Scene scene : scenes) {
            Integer frames = framesBySceneId.get(scene.getId());
            if (frames != null && frames >= 1 && frames <= 18_000) scene.setDurationInFrames(frames);
        }
        sceneRepository.saveAll(scenes);
        applyTotalDuration(project, scenes);
        return toResponse(project, current, scenes);
    }

    @Transactional
    public ScriptResponse submitForReview(String projectId, String currentUserId) {
        ClipProject project = lockOrThrow(projectId);
        requireStatus(project, ScriptStatus.DRAFT, ScriptStatus.CHANGE_REQUESTED);
        workspaceAccess.requireProjectRole(projectId, currentUserId, java.util.Set.of(WorkspaceRole.WRITER));
        if (teamRules != null) teamRules.requireCoverageBeforeSubmit(projectId);

        ScriptVersion current = currentVersion(project);
        List<Scene> scenes = scenesOf(current);
        if (scenes.isEmpty()) {
            throw ApiException.badRequest("A script needs at least one scene before it can be reviewed");
        }

        if(stem!=null)stem.submission(project,current);
        ProjectStatus from = project.getPipelineStatus();
        statusHistoryService.validateTransition(from, ProjectStatus.SCRIPT_REVIEW);

        project.setScriptStatus(ScriptStatus.IN_REVIEW);
        current.setStatus(ScriptStatus.IN_REVIEW);
        versionRepository.save(current);
        projectRepository.save(project);
        statusHistoryService.record(
            project, from, authService.findUserOrThrow(currentUserId), "Script submitted for review");
        if (contributions != null) contributions.record(projectId, currentUserId, com.stemotion.domain.collab.entity.CollabEnums.ContributionType.SCRIPT_SUBMITTED, current.getId());

        return toResponse(project, current, scenes);
    }

    /** Reviewer accepts the script; it becomes available to the producer. */
    @Transactional
    public ScriptResponse approve(String projectId, ReviewDecisionRequest request, String reviewerId) {
        if(request!=null && request.changeTarget()!=null)throw ApiException.badRequest("changeTarget only allowed on request-changes");
        if(stem==null && request!=null && request.stemAssessment()!=null)throw ApiException.badRequest("STEM is disabled");
        ClipProject project = lockOrThrow(projectId);
        workspaceAccess.requireReviewerNotAdminBypass(projectId, reviewerId);
        if (reviewGuard != null) reviewGuard.requireIndependentScriptReviewer(project, reviewerId);
        var stemTicket=stem==null?null:stem.prepare(project,currentVersion(project),reviewerId,"SCRIPT",request==null?null:request.stemAssessment(),request==null?null:request.note());
        if(stemTicket!=null && stemTicket.replay())return findById(projectId);
        requireStatus(project, ScriptStatus.IN_REVIEW);

        ProjectStatus from = project.getPipelineStatus();
        statusHistoryService.validateTransition(from, ProjectStatus.APPROVED);

        ScriptVersion current = currentVersion(project);
        current.setStatus(ScriptStatus.APPROVED);
        current.setReviewNote(request == null ? null : request.note());
        project.setScriptStatus(ScriptStatus.APPROVED);

        versionRepository.save(current);
        projectRepository.save(project);
        statusHistoryService.recordReview(
            project, from, authService.findUserOrThrow(reviewerId),
            com.stemotion.domain.project.entity.StatusHistory.TargetType.SCRIPT, current.getId(),
            com.stemotion.domain.project.entity.StatusHistory.Decision.APPROVED,
            request == null ? null : request.note());

        if(stem!=null)stem.finish(project,stemTicket);
        if (contributions != null) contributions.record(projectId, reviewerId, com.stemotion.domain.collab.entity.CollabEnums.ContributionType.REVIEW_DECIDED, current.getId());
        return toResponse(project, current, scenesOf(current));
    }

    /**
     * A return without a reason leaves the writer or producer guessing, so returning a script or a
     * clip needs one; it is stored with the decision and shown in the history.
     */
    public static String requireReason(String note) {
        if (note == null || note.isBlank()) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "REVIEW_REASON_REQUIRED",
                "Cần ghi lý do khi trả về (gửi {\"note\": \"...\"})");
        }
        return note.trim();
    }

    /**
     * Reviewer returns the script. A fresh version is opened and seeded with a
     * copy of the reviewed scenes, so the writer edits a new revision while the
     * reviewed one stays intact for the diff view. All of it commits together.
     */
    @Transactional
    public ScriptResponse requestChanges(String projectId, ReviewDecisionRequest request, String reviewerId) {
        String reason = requireReason(request == null ? null : request.note());
        if(request!=null && request.stemAssessment()!=null)throw ApiException.badRequest("Assessment is not accepted on request-changes");
        if(stem==null && request!=null && request.changeTarget()!=null)throw ApiException.badRequest("STEM is disabled");
        ClipProject project = lockOrThrow(projectId);
        workspaceAccess.requireReviewerNotAdminBypass(projectId, reviewerId);
        if (reviewGuard != null) reviewGuard.requireIndependentScriptReviewer(project, reviewerId);
        var changeTicket=stem==null?null:stem.beginChange(project,reviewerId,request==null?null:request.changeTarget(),reason);
        if(changeTicket!=null && changeTicket.copiedVersion()!=null) {
            ScriptVersion copiedVersion=versionOrThrow(changeTicket.copiedVersion(),projectId);
            return toResponse(project,copiedVersion,scenesOf(copiedVersion));
        }
        requireStatus(project, ScriptStatus.IN_REVIEW);

        ProjectStatus from = project.getPipelineStatus();
        statusHistoryService.validateTransition(from, ProjectStatus.DRAFT);

        ScriptVersion reviewed = currentVersion(project);
        reviewed.setStatus(ScriptStatus.CHANGE_REQUESTED);
        reviewed.setReviewNote(reason);
        reviewed.setIsCurrent(false);
        versionRepository.save(reviewed);

        ScriptVersion next = versionRepository.save(ScriptVersion.builder()
            .versionNo(reviewed.getVersionNo() + 1)
            .title(reviewed.getTitle())
            .summary(reviewed.getSummary())
            .status(ScriptStatus.CHANGE_REQUESTED)
            .reviewNote(reason)
            .isCurrent(true)
            .project(project)
            .createdBy(authService.findUserOrThrow(reviewerId))
            .build());

        var copy = copyScenes(scenesOf(reviewed), next);
        List<Scene> copied = copy.scenes();
        if(stem!=null)stem.copy(reviewed.getId(),next.getId(),copy.oldToNew());
        project.setScriptStatus(ScriptStatus.CHANGE_REQUESTED);
        projectRepository.save(project);
        statusHistoryService.recordReview(
            project, from, authService.findUserOrThrow(reviewerId),
            com.stemotion.domain.project.entity.StatusHistory.TargetType.SCRIPT, reviewed.getId(),
            com.stemotion.domain.project.entity.StatusHistory.Decision.REJECTED,
            reason);

        if(stem!=null)stem.finishChange(changeTicket,next.getId());
        if (contributions != null) contributions.record(projectId, reviewerId, com.stemotion.domain.collab.entity.CollabEnums.ContributionType.REVIEW_DECIDED, reviewed.getId());
        return toResponse(project, next, copied);
    }

    @Transactional
    public void delete(String projectId, String actorId) {
        ClipProject project = lockOrThrow(projectId);
        if (Boolean.TRUE.equals(project.getArchived())) return;
        if (project.getVideoStatus() == VideoStatus.RENDERING) {
            throw com.stemotion.core.exception.ApiException.conflict("Cancel the running render before archiving this project");
        }
        var from = project.getPipelineStatus();
        project.setArchived(true);
        projectRepository.save(project);
        statusHistoryService.record(project, from, authService.findUserOrThrow(actorId), "Project archived");
    }

    // ------------------------------------------------------------- shared API

    /** How long a request waits for another decision on the same project before 409 PROJECT_BUSY. */
    @Value("${app.project-lock-timeout:5s}")
    private String projectLockTimeout = "5s";

    /**
     * Loads the project with its row locked (SELECT ... FOR UPDATE) for the rest of the transaction.
     * Every change of scriptStatus, videoStatus or archived calls this first, before any state check
     * and before any STEM lock, so concurrent decisions are serialised and the second one reads the
     * state the first one left (BR-NEW-C). Lock order: project, script version, workspace,
     * composition, render job. The project's workspace must be writable (BR-NEW-D): its status is
     * read after the project lock, under FOR SHARE on the workspace row, so a status change in
     * progress is waited for and this write's outcome is seen by the next one.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public ClipProject lockOrThrow(String projectId) {
        ClipProject project = lockIgnoringWorkspaceStatus(projectId);
        requireWritableWorkspace(project);
        return project;
    }

    /**
     * The same lock for the two writes allowed in a read-only workspace: a render callback, whose
     * result must never be lost, and cancelling a render.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public ClipProject lockIgnoringWorkspaceStatus(String projectId) {
        projectRepository.setLocalLockTimeout(projectLockTimeout);
        return projectRepository.lockById(projectId)
            .orElseThrow(() -> ApiException.notFound("ClipProject", projectId));
    }

    /**
     * BR-NEW-D: refuses any write in an INACTIVE or ARCHIVED workspace (409 WORKSPACE_READ_ONLY).
     * The status is always read from the database (never from a Workspace already loaded, which may
     * be stale), share-locked inside a write transaction; the workspace id needs no proxy load.
     */
    public void requireWritableWorkspace(ClipProject project) {
        var workspace = project.getWorkspace();
        if (workspace == null) return;
        projectRepository.workspaceStatusOfProjectForWrite(project.getId()).ifPresent(status ->
            com.stemotion.domain.workspace.service.WorkspaceGuard.requireWritable(workspace.getId(), status));
    }

    /**
     * BR-NEW-D for a caller that holds only the project id: a pre-check before slow work (an AI
     * call), so no lock is held; the write that follows checks again.
     */
    @Transactional(readOnly = true)
    public void requireWritableWorkspaceOfProject(String projectId) {
        projectRepository.workspaceStatusOfProject(projectId).ifPresent(status ->
            com.stemotion.domain.workspace.service.WorkspaceGuard.requireWritable(null, status));
    }

    /** BR-NEW-D, for writes that start from a workspace rather than a project (share-locked in a write). */
    @Transactional
    public void requireWritableWorkspace(String workspaceId) {
        com.stemotion.domain.workspace.service.WorkspaceGuard.requireWritable(workspaceId,
            projectRepository.workspaceStatusForWrite(workspaceId).orElseThrow(() -> ApiException.notFound("Workspace", workspaceId)));
    }

    @Transactional(readOnly = true)
    public ClipProject getOrThrow(String projectId) {
        return projectRepository.findById(projectId)
            .orElseThrow(() -> ApiException.notFound("ClipProject", projectId));
    }

    @Transactional(readOnly = true)
    public ScriptVersion currentVersion(ClipProject project) {
        return versionRepository.findFirstByProjectIdAndIsCurrentTrue(project.getId())
            .or(() -> versionRepository.findFirstByProjectIdOrderByVersionNoDesc(project.getId()))
            .orElseThrow(() -> ApiException.notFound("ScriptVersion for project", project.getId()));
    }

    private ScriptVersion lockCurrentVersion(ClipProject project) {
        return versionRepository.lockCurrentByProjectId(project.getId()).orElseGet(() -> currentVersion(project));
    }

    /** Called only inside the short write transaction, never while waiting for TTS.
     * A version switch may cause the row-lock query to return no row after waiting;
     * refuse that result rather than falling back to an unlocked latest version.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public ScriptVersion lockVersionForMeasurement(ClipProject project) {
        return versionRepository.lockCurrentByProjectId(project.getId())
            .orElseThrow(() -> ApiException.conflict("The current script version changed; reload before syncing"));
    }

    public static void requireMeasuredVersion(String resource, ScriptVersion current, String measuredVersionId,
                                              int currentRevision, int measuredRevision) {
        if (measuredVersionId == null || !measuredVersionId.equals(current.getId())) {
            ApiException error = ApiException.staleRevision(resource, currentRevision, measuredRevision,
                "The script version changed while measuring audio; reload before syncing");
            error.getDetails().put("currentVersionId", current.getId());
            error.getDetails().put("baseVersionId", measuredVersionId);
            throw error;
        }
    }

    public static int draftRevisionOf(ScriptVersion version) {
        return version.getDraftRevision() == null ? 0 : version.getDraftRevision();
    }

    /** {@code details.resource} of a stale draft save or sync. */
    public static final String SCRIPT_DRAFT = "SCRIPT_DRAFT";

    public static ApiException staleDraft(int currentRevision, int baseRevision, String action) {
        return ApiException.staleRevision(SCRIPT_DRAFT, currentRevision, baseRevision,
            "The draft is now at revision " + currentRevision + " (your " + action + " started from "
                + baseRevision + "); reload it before trying again");
    }

    public List<Scene> scenesOf(ScriptVersion version) {
        return sceneRepository.findByScriptVersionIdOrderByOrderNoAsc(version.getId());
    }

    public ScriptResponse toResponse(ClipProject project, ScriptVersion version, List<Scene> scenes) {
        List<SceneResponse> sceneResponses = sceneMapper.toResponses(scenes);
        return new ScriptResponse(
            project.getId(),
            project.getTitle(),
            project.getSubject(),
            project.getGradeLevel(),
            project.getTotalDurationSeconds(),
            project.getScriptStatus(),
            project.getVideoStatus(),
            project.getFps(),
            sceneResponses,
            project.getWorkspace().getId(),
            project.getOwner().getId(),
            project.getOwner().getFullName(),
            version.getVersionNo(),
            project.getVideoUrl(),
            project.getCreatedAt(),
            visualThemeOf(version),
            draftRevisionOf(version),
            curriculum.find(project.getCurriculumCode()).orElse(null)
        );
    }

    private String visualThemeOf(ScriptVersion version) {
        if (compositionRepository == null || version.getId() == null) return "default";
        // Only the theme column, not the composition's scene JSON (DB performance plan 2.12).
        return compositionRepository.findVisualThemeByScriptVersionId(version.getId()).orElse("default");
    }

    // --------------------------------------------------------------- internals

    private List<Scene> replaceScenes(ScriptVersion version, List<SceneRequest> requests) {
        List<Scene> existing = sceneRepository.findForUpdateByScriptVersionId(version.getId());
        List<SceneRequest> incoming = requests == null ? List.of() : requests;
        java.util.Map<String, Scene> byId = new java.util.HashMap<>();
        for (Scene scene : existing) {
            byId.put(scene.getId(), scene);
            String legacyId = sceneMapper.legacyClientId(scene);
            if (legacyId != null && !legacyId.isBlank() && !byId.containsKey(legacyId)) byId.put(legacyId, scene);
        }
        java.util.Set<String> received = new java.util.HashSet<>();
        java.util.Set<String> retained = new java.util.HashSet<>();
        List<Scene> matches = new java.util.ArrayList<>();
        // Validate the full identity/deletion plan before mutating any managed row.
        for (int i = 0; i < incoming.size(); i++) {
            String id = incoming.get(i).getId();
            Scene match = null;
            if (id != null && !id.isBlank()) {
                if (!received.add(id)) throw ApiException.badRequest("Duplicate scene ID in draft");
                match = byId.get(id);
                if (match == null && id.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
                    throw ApiException.badRequest("Scene ID does not belong to the current script version; reload the draft");
                }
            } else if (!existing.isEmpty()) {
                // Compatibility for older id-less clients: in-place edits only.
                if (incoming.size() != existing.size()) throw ApiException.badRequest("Scene IDs are required when adding or removing scenes");
                match = existing.get(i);
            }
            if (match != null && !retained.add(match.getId())) throw ApiException.badRequest("Scene occurs more than once in draft");
            matches.add(match);
        }
        List<Scene> removed = existing.stream().filter(scene -> !retained.contains(scene.getId())).toList();
        for (Scene scene : removed) {
            if (sceneRepository.hasFeedback(scene.getId())) {
                throw ApiException.badRequest("Cannot delete a scene with feedback; review history must be preserved");
            }
        }
        List<Scene> scenes = new java.util.ArrayList<>(incoming.size());
        for (int i = 0; i < incoming.size(); i++) {
            Scene scene = matches.get(i);
            if (scene == null) scene = sceneMapper.toEntity(incoming.get(i), i + 1, version);
            else sceneMapper.updateEntity(scene, incoming.get(i), i + 1, version);
            scenes.add(scene);
        }
        sceneRepository.deleteAll(removed);
        return sceneRepository.saveAll(scenes);
    }

    private record SceneCopy(List<Scene> scenes, java.util.Map<String,String> oldToNew) {}
    private SceneCopy copyScenes(List<Scene> source, ScriptVersion target) {
        java.util.Map<Scene,String> originals = new java.util.IdentityHashMap<>();
        List<Scene> copies = new java.util.ArrayList<>();
        for(Scene original:source) {
            Scene copy=Scene.builder().orderNo(original.getOrderNo()).sceneType(original.getSceneType())
                .title(original.getTitle()).narration(original.getNarration()).durationInFrames(original.getDurationInFrames())
                .props(original.getProps()).lineageId(original.lineage()).scriptVersion(target).build();
            copies.add(copy); originals.put(copy,original.getId());
        }
        List<Scene> saved=sceneRepository.saveAll(copies);
        java.util.Map<String,String> map=new java.util.LinkedHashMap<>();
        for(Scene copy:copies) {
            if(copy.getId()==null||originals.get(copy)==null){
                if(stem!=null)throw ApiException.conflict("Copy did not allocate a scene identity");
                continue; // Legacy bare-service mocks do not allocate database ids.
            }
            if(map.put(originals.get(copy),copy.getId())!=null)throw ApiException.conflict("Duplicate source scene");
        }
        return new SceneCopy(saved,java.util.Map.copyOf(map));
    }

    private void applyTotalDuration(ClipProject project, List<Scene> scenes) {
        int frames = scenes.stream()
            .mapToInt(scene -> scene.getDurationInFrames() == null ? 0 : scene.getDurationInFrames())
            .sum();
        project.setTotalDurationSeconds(durationSeconds(frames, project.getFps()));
        projectRepository.save(project);
    }

    /**
     * The clip length shown on project cards and studio headers. Script drafts and production
     * compositions both use this, so every place reports the same rounded number.
     */
    public static int durationSeconds(int totalFrames, Integer fps) {
        int rate = fps == null || fps <= 0 ? 30 : fps;
        return Math.round((float) totalFrames / rate);
    }

    private ScriptVersion versionOrThrow(String versionId, String projectId) {
        ScriptVersion version = versionRepository.findById(versionId)
            .orElseThrow(() -> ApiException.notFound("ScriptVersion", versionId));
        if (!version.getProject().getId().equals(projectId)) {
            throw ApiException.badRequest("Version " + versionId + " does not belong to project " + projectId);
        }
        return version;
    }

    /** Only the writer who owns the project may hand it to the reviewers. */
    private void requireOwner(ClipProject project, String userId) {
        if (!project.getOwner().getId().equals(userId)) {
            throw ApiException.badRequest("Only the project owner can submit this script for review");
        }
    }

    private void requireStatus(ClipProject project, ScriptStatus... allowed) {
        requireActive(project);
        for (ScriptStatus status : allowed) {
            if (project.getScriptStatus() == status) {
                return;
            }
        }
        throw ApiException.badRequest(
            "Script is " + project.getScriptStatus() + "; this transition is not allowed from that state"
        );
    }

    public void requireActive(ClipProject project) {
        if (Boolean.TRUE.equals(project.getArchived())) {
            throw ApiException.conflict("An archived project cannot be changed");
        }
        requireWritableWorkspace(project);
    }

    private static ScriptSummaryResponse toSummary(com.stemotion.domain.project.repository.ProjectSummaryRow row) {
        return new ScriptSummaryResponse(
            row.id(),
            row.title(),
            row.subject(),
            row.gradeLevel(),
            row.curriculumCode(),
            row.totalDurationSeconds(),
            row.scriptStatus(),
            row.videoStatus(),
            row.ownerName(),
            row.sceneCount() == null ? 0 : row.sceneCount().intValue(),
            row.updatedAt()
        );
    }

    /** A version is sent once: its submission is the first one after it was opened. */
    private static ScriptVersionResponse toVersionResponse(ScriptVersion version, List<java.time.LocalDateTime> submissions) {
        return new ScriptVersionResponse(
            version.getId(),
            version.getVersionNo(),
            version.getTitle(),
            version.getSummary(),
            version.getStatus(),
            version.getReviewNote(),
            version.getIsCurrent(),
            version.getCreatedBy().getId(),
            version.getCreatedBy().getFullName(),
            version.getCreatedAt(),
            submissions.stream().filter(at -> !at.isBefore(version.getCreatedAt())).findFirst().orElse(null)
        );
    }
}
