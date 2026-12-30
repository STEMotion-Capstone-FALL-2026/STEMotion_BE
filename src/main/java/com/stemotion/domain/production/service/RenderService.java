package com.stemotion.domain.production.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stemotion.core.enums.StemEnums.RenderResolution;
import com.stemotion.core.enums.StemEnums.RenderStatus;
import com.stemotion.core.enums.StemEnums.ScriptStatus;
import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.service.AuthService;
import com.stemotion.domain.production.dto.ProductionDtos.RenderCallbackRequest;
import com.stemotion.domain.production.dto.ProductionDtos.RenderJobResponse;
import com.stemotion.domain.production.dto.ProductionDtos.StartRenderRequest;
import com.stemotion.domain.production.entity.Composition;
import com.stemotion.domain.production.entity.RenderJob;
import com.stemotion.domain.production.repository.RenderJobRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.script.entity.ScriptVersion;
import com.stemotion.domain.script.service.ScriptService;
import com.stemotion.integration.client.RenderServiceClient;
import com.stemotion.integration.config.IntegrationProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Producer-side orchestration: hand an approved script to the Remotion worker
 * pool and track progress. Rendering itself happens in the Node service.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RenderService {

    /** The Remotion composition that stitches the scene list into one clip. */
    private static final String COMPOSITION_ID = "FullSTEMVideo";

    private final RenderJobRepository renderJobRepository;
    private final ClipProjectRepository projectRepository;
    private final ScriptService scriptService;
    private final CompositionService compositionService;
    private final ObjectMapper objectMapper;
    private final RenderServiceClient renderClient;
    private final AuthService authService;
    private final IntegrationProperties properties;
    private final ClipArtifactService clipArtifactService;
    @Autowired(required=false)
    private com.stemotion.domain.stem.StemArtifactService stemArtifacts;
    @Autowired(required=false)
    private com.stemotion.domain.notification.InAppNotificationService notices;
    @Autowired(required=false)
    private com.stemotion.domain.stem.StemService stemService;


    /**
     * Queues a render of the producer's composition of the approved script,
     * or of the approved script itself when the producer has not edited it.
     *
     * <p>Only an approved script may be rendered: producing a clip from an
     * unreviewed script would put unchecked content in front of students.
     */
    @Transactional
    public RenderJobResponse start(String projectId, StartRenderRequest request, String currentUserId) {
        return startFrozen(projectId,request,currentUserId,null);
    }

    private RenderJobResponse startFrozen(String projectId, StartRenderRequest request,String currentUserId,String approvalSnapshot) {
        ClipProject project = requireRenderable(projectId);
        if(stemArtifacts!=null)stemArtifacts.lock(project);
        // Rendering an approved clip again (its render failed): the MP4 still belongs to that approval.
        if(approvalSnapshot==null&&stemArtifacts!=null&&project.getVideoStatus()==VideoStatus.APPROVED)approvalSnapshot=stemArtifacts.currentApproval(project);
        ScriptVersion version = scriptService.currentVersion(project);
        if(stemService!=null)stemService.checkRenderFingerprint(project,version,currentUserId);
        CompositionService.RenderInput input = compositionService.renderInput(version);
        if (input.scenes().isEmpty()) {
            throw ApiException.badRequest("The approved script has no scenes to render");
        }
        String theme = input.composition() == null ? VisualThemes.DEFAULT : input.composition().getVisualTheme();
        Map<String, Object> props = toScriptProps(project, input.scenes(), theme);
        Map<String, Object> stem = stemOverlay(version);
        if (stem != null) props.put("stem", stem);
        return enqueueNew(project, version, props, input.composition(),
            input.revision(), request.ttsVoice(), currentUserId, approvalSnapshot);
    }

    /**
     * The STEM brief text the video draws over its scenes (S-T-E-M chip, STEM opening and
     * summary). Optional: without it the clip renders exactly as before.
     */
    private Map<String, Object> stemOverlay(ScriptVersion version) {
        if (stemService == null) return null;
        try {
            return stemService.videoOverlay(version);
        } catch (RuntimeException ex) {
            log.warn("STEM overlay skipped for version {}: {}", version.getId(), ex.getMessage());
            return null;
        }
    }

    private ClipProject requireRenderable(String projectId) {
        ClipProject project = scriptService.lockOrThrow(projectId);
        scriptService.requireActive(project);

        if (project.getScriptStatus() != ScriptStatus.APPROVED) {
            throw ApiException.badRequest(
                "Script is " + project.getScriptStatus() + "; only an approved script can be rendered"
            );
        }
        if (project.getVideoStatus() == VideoStatus.PUBLISHED) {
            throw ApiException.conflict("The clip is already published");
        }
        if (project.getVideoStatus() == VideoStatus.WITHDRAWN) {
            throw PublicationWithdrawalService.withdrawnProject(project.getId());
        }
        if (project.getVideoStatus() == VideoStatus.RENDERING || renderJobRepository.existsByProjectIdAndStatusIn(
                project.getId(), List.of(RenderStatus.QUEUED, RenderStatus.PROCESSING))) {
            throw ApiException.conflict("A render is already running for this project");
        }
        return project;
    }

    /**
     * Render progress moves a project between NOT_RENDERED and RENDERING (and to IN_QA when it
     * completes). A clip already in review or approved keeps that state: its composition is frozen
     * there, so the render draws exactly what was reviewed (web-first review, BE-P0-5).
     */
    private void moveProduction(ClipProject project, VideoStatus status) {
        VideoStatus current = project.getVideoStatus();
        if (current == VideoStatus.NOT_RENDERED || current == VideoStatus.RENDERING) {
            project.setVideoStatus(status);
        }
        projectRepository.save(project);
    }

    private RenderJobResponse enqueueNew(ClipProject project, ScriptVersion version, Map<String, Object> scriptProps,
                                         Composition composition, Integer compositionRevision, String ttsVoice,
                                         String currentUserId,String approvalSnapshot) {
        // Proposal output contract: clamp legacy requests to 1080p30.
        RenderResolution resolution = RenderResolution.RES_1080P;
        int fps = 30;

        RenderJob job = renderJobRepository.save(RenderJob.builder()
            .project(project)
            .scriptVersion(version)
            .requestedBy(authService.findUserOrThrow(currentUserId))
            .status(RenderStatus.QUEUED)
            .progress(0)
            .stage("Đang xếp hàng kết xuất")
            .resolution(resolution)
            .fps(fps)
            .ttsVoice(ttsVoice)
            .attemptCount(1)
            .composition(composition)
            .compositionRevision(compositionRevision)
            .inputProps(writeProps(scriptProps))
            .build());

        if(stemArtifacts!=null)stemArtifacts.freeze(job,approvalSnapshot);
        moveProduction(project, VideoStatus.RENDERING);

        String jobId = job.getId();
        String projectId = project.getId();
        Runnable dispatch = () -> dispatch(jobId, projectId, scriptProps, resolution, fps, ttsVoice);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            // The worker reports progress against this job id at once, so it must not hear about
            // the job before the row is committed (the first callback used to get a 404).
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { dispatch.run(); }
            });
            return RenderJobResponse.from(job, null);
        }
        RenderServiceClient.EnqueueResult result = renderClient.enqueue(
            jobId, COMPOSITION_ID, scriptProps, resolution.getWidth(), resolution.getHeight(), fps, ttsVoice);
        job.setExternalJobId(result.externalJobId());
        renderJobRepository.save(job);
        return RenderJobResponse.from(job, result.estimatedSeconds());
    }

    /**
     * Hands a committed job to the worker. Runs after the request's transaction, so a worker that
     * cannot be reached marks the job failed and frees the project instead of failing the request.
     */
    private void dispatch(String jobId, String projectId, Map<String, Object> scriptProps,
                          RenderResolution resolution, int fps, String ttsVoice) {
        try {
            RenderServiceClient.EnqueueResult result = renderClient.enqueue(
                jobId, COMPOSITION_ID, scriptProps, resolution.getWidth(), resolution.getHeight(), fps, ttsVoice);
            renderJobRepository.setExternalJobId(jobId, result.externalJobId());
        } catch (RuntimeException ex) {
            log.error("Render job {} could not be handed to the worker: {}", jobId, ex.getMessage());
            if (renderJobRepository.failQueued(jobId, "Render worker unreachable: " + ex.getMessage(),
                    RenderStatus.QUEUED, RenderStatus.FAILED) > 0) {
                projectRepository.moveVideoStatus(projectId, VideoStatus.RENDERING, VideoStatus.NOT_RENDERED);
            }
        }
    }

    @Transactional(readOnly = true)
    public RenderJobResponse getStatus(String jobId) {
        return RenderJobResponse.from(getOrThrow(jobId), null);
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<RenderJobResponse> findByProject(String projectId,
            com.stemotion.core.web.PageParams paging) {
        scriptService.getOrThrow(projectId);
        return renderJobRepository.findHistoryRows(projectId, paging.pageable())
            .map(row -> new RenderJobResponse(row.id(), row.projectId(), row.status(), row.progress(), row.stage(),
                row.videoUrl(), row.errorMessage(), null, row.createdAt(), row.scriptVersionNo(),
                row.compositionRevision()));
    }

    @Transactional(readOnly = true)
    public List<RenderJobResponse> findByProject(String projectId) {
        scriptService.getOrThrow(projectId);
        // Projection: no input props JSON, version number joined in (DB performance plan 2.9).
        return renderJobRepository.findHistoryRows(projectId).stream()
            .map(row -> new RenderJobResponse(row.id(), row.projectId(), row.status(), row.progress(), row.stage(),
                row.videoUrl(), row.errorMessage(), null, row.createdAt(), row.scriptVersionNo(),
                row.compositionRevision()))
            .toList();
    }

    /**
     * Applies a progress update from the worker. A completed clip moves into QA
     * so a reviewer sees it before it can be published.
     *
     * <p>The caller (RenderController) extracts the {@code X-Render-Api-Key}
     * header and passes it here for validation against the configured shared
     * secret. This prevents external actors from spoofing render progress or
     * injecting malicious video URLs.
     */
    @Transactional
    public RenderJobResponse applyCallback(String apiKey, RenderCallbackRequest callback) {
        validateRenderApiKey(apiKey);

        // Project row first (shared lock order), then the job, loaded fresh after the wait. A
        // callback is accepted even in a read-only workspace (BR-NEW-D): a result is never lost.
        String projectId = renderJobRepository.findProjectIdById(callback.jobId())
            .or(() -> renderJobRepository.findProjectIdByExternalJobId(callback.jobId()))
            .orElseThrow(() -> ApiException.notFound("RenderJob", callback.jobId()));
        scriptService.lockIgnoringWorkspaceStatus(projectId);
        RenderJob job = renderJobRepository.findById(callback.jobId())
            .or(() -> renderJobRepository.findByExternalJobId(callback.jobId()))
            .orElseThrow(() -> ApiException.notFound("RenderJob", callback.jobId()));

        boolean currentArtifact=stemArtifacts==null||stemArtifacts.callback(job,callback);

        // Duplicate completion and late progress must never undo QA approval,
        // cancellation or a terminal failure.
        if (job.getStatus() == RenderStatus.COMPLETED || job.getStatus() == RenderStatus.FAILED) {
            return RenderJobResponse.from(job, null);
        }
        if (callback.status() == RenderStatus.COMPLETED
                && (callback.videoUrl() == null || callback.videoUrl().isBlank())) {
            throw ApiException.badRequest("A completed render must include its video URL");
        }

        if (callback.status() != null) {
            job.setStatus(callback.status());
        }
        if (callback.progress() != null) {
            job.setProgress(Math.max(job.getProgress(), Math.max(0, Math.min(100, callback.progress()))));
        }
        if (callback.stage() != null) {
            job.setStage(callback.stage());
        }
        if (callback.videoUrl() != null) {
            job.setVideoUrl(callback.videoUrl());
        }
        if (callback.errorMessage() != null) {
            job.setErrorMessage(callback.errorMessage());
        }
        renderJobRepository.save(job);

        ClipProject project = job.getProject();
        if (job.getStatus() == RenderStatus.COMPLETED) {
            job.setProgress(100);
            var artifact=clipArtifactService.recordCompleted(job, callback.captionSync(), callback.file());
            if(stemArtifacts!=null)stemArtifacts.completed(job,artifact,callback);
            if(currentArtifact){
                project.setVideoUrl(job.getVideoUrl());
                boolean toReview = project.getVideoStatus() == VideoStatus.NOT_RENDERED
                    || project.getVideoStatus() == VideoStatus.RENDERING;
                moveProduction(project, VideoStatus.IN_QA);
                if (notices != null) {
                    notices.announce(com.stemotion.domain.notification.NotificationMessages
                        .renderCompleted(project.getId(), project.getTitle(),
                            project.getVideoStatus() == VideoStatus.APPROVED));
                    // Finishing the render hands the clip to the reviewer without anyone pressing submit.
                    if (toReview) com.stemotion.domain.notification.NotificationMessages.transition(project.getId(),
                        job.getRequestedBy() == null ? null : job.getRequestedBy().getId(), project.getTitle(),
                        com.stemotion.domain.project.entity.ProjectStatus.CLIP_REVIEW).ifPresent(notices::announce);
                }
                // The reviewer approves against this snapshot; submit-video-review takes the same one.
                if (toReview && stemService != null) {
                    stemService.snapshotRenderedForReview(project, job.getScriptVersion(),
                        job.getRequestedBy() == null ? null : job.getRequestedBy().getId());
                }
            }
        } else if (job.getStatus() == RenderStatus.FAILED) {
            return RenderJobResponse.from(handleFailure(job), null);
        }

        return RenderJobResponse.from(job, null);
    }

    /**
     * Requeues a failed render automatically, up to the attempt budget from the
     * project proposal (three tries). Only the final failure is escalated, so a
     * transient worker crash never needs a human to press retry.
     *
     * <p>The retry reuses the same job row and increments its attempt counter,
     * which keeps one render job per producer request rather than scattering
     * the history across rows.
     */
    private RenderJob handleFailure(RenderJob job) {
        ClipProject project = job.getProject();
        int maxAttempts = properties.getRender().getMaxAttempts();

        if (job.getAttemptCount() >= maxAttempts) {
            log.error("Render job {} gave up after {} attempts: {}",
                job.getId(), job.getAttemptCount(), job.getErrorMessage());
            moveProduction(project, VideoStatus.NOT_RENDERED);
            if (notices != null) notices.announce(com.stemotion.domain.notification.NotificationMessages
                .renderFailed(project.getId(), project.getTitle(), job.getErrorMessage()));
            return renderJobRepository.save(job);
        }

        int nextAttempt = job.getAttemptCount() + 1;
        if(stemArtifacts!=null){
            // P5 retries have a distinct job/attempt binding; old callbacks cannot complete the replacement.
            renderJobRepository.saveAndFlush(job);
            var response=enqueueNew(project,job.getScriptVersion(),propsOf(job),job.getComposition(),job.getCompositionRevision(),job.getTtsVoice(),job.getRequestedBy().getId(),stemArtifacts.approvalForJob(job.getId()));
            var replacement=getOrThrow(response.jobId());replacement.setAttemptCount(nextAttempt);
            return renderJobRepository.save(replacement);
        }
        log.warn("Render job {} failed on attempt {} ({}), retrying as attempt {}",
            job.getId(), job.getAttemptCount(), job.getErrorMessage(), nextAttempt);

        try {
            RenderServiceClient.EnqueueResult result = renderClient.enqueue(
                job.getId(),
                COMPOSITION_ID,
                propsOf(job),
                1920,
                1080,
                30,
                job.getTtsVoice()
            );

            job.setResolution(RenderResolution.RES_1080P);
            job.setFps(30);
            job.setExternalJobId(result.externalJobId());
            job.setStatus(RenderStatus.QUEUED);
            job.setProgress(0);
            job.setStage("Thử lại lần " + nextAttempt + "/" + maxAttempts);
            job.setAttemptCount(nextAttempt);
            // The clip is on its way again, so the project stays in production.
            moveProduction(project, VideoStatus.RENDERING);
        } catch (Exception ex) {
            // The render service is unreachable; stop here rather than spinning.
            log.error("Render job {} could not be requeued: {}", job.getId(), ex.getMessage());
            job.setAttemptCount(nextAttempt);
            job.setErrorMessage(job.getErrorMessage() + " | retry failed: " + ex.getMessage());
            moveProduction(project, VideoStatus.NOT_RENDERED);
        }

        return renderJobRepository.save(job);
    }

    /**
     * Renders the MP4 of a composition the reviewer approved in the web player (BE-P0-5). The
     * project stays APPROVED while it renders; a render already under way brings the clip instead.
     */
    @Transactional
    public void renderApproved(String projectId, String userId) {
        renderApproved(projectId,userId,null);
    }

    @Transactional
    public void renderApproved(String projectId, String userId,String approvalSnapshot) {
        if (renderJobRepository.existsByProjectIdAndStatusIn(projectId,
                List.of(RenderStatus.QUEUED, RenderStatus.PROCESSING))) {
            return;
        }
        startFrozen(projectId, new StartRenderRequest(null, null, null), userId,approvalSnapshot);
    }

    /** Whether a render of the project is queued or under way. */
    @Transactional(readOnly = true)
    public boolean hasActiveRender(String projectId) {
        return renderJobRepository.existsByProjectIdAndStatusIn(projectId,
            List.of(RenderStatus.QUEUED, RenderStatus.PROCESSING));
    }

    /** Re-queues a failed job manually, outside the automatic budget. */
    @Transactional
    public RenderJobResponse retry(String jobId, String currentUserId) {
        lockProjectOfJob(jobId);
        RenderJob failed = getOrThrow(jobId);
        if (failed.getStatus() != RenderStatus.FAILED) {
            throw ApiException.badRequest("Only a failed job can be retried");
        }

        // Same composition version as the failed job, even if the draft changed since.
        ClipProject project = requireRenderable(failed.getProject().getId());
        String approvalSnapshot = null;
        if (stemArtifacts != null) {
            approvalSnapshot = stemArtifacts.approvalForJob(failed.getId());
            if (approvalSnapshot == null && project.getVideoStatus() == VideoStatus.APPROVED) {
                approvalSnapshot = stemArtifacts.currentApproval(project);
            }
        }
        RenderJobResponse response = enqueueNew(project, failed.getScriptVersion(), propsOf(failed),
            failed.getComposition(), failed.getCompositionRevision(), failed.getTtsVoice(), currentUserId, approvalSnapshot);

        RenderJob retried = getOrThrow(response.jobId());
        int maxAttempts = properties.getRender().getMaxAttempts();
        int nextAttempt = failed.getAttemptCount() >= maxAttempts ? 1 : failed.getAttemptCount() + 1;
        retried.setAttemptCount(nextAttempt);
        renderJobRepository.save(retried);

        return RenderJobResponse.from(retried, response.estimatedSeconds());
    }

    @Transactional
    public void cancel(String jobId) {
        // Stopping a render stays possible in a read-only workspace (BR-NEW-D).
        scriptService.lockIgnoringWorkspaceStatus(renderJobRepository.findProjectIdById(jobId)
            .orElseThrow(() -> ApiException.notFound("RenderJob", jobId)));
        RenderJob job = getOrThrow(jobId);
        if (job.getStatus() == RenderStatus.COMPLETED) {
            throw ApiException.badRequest("A completed render cannot be cancelled");
        }
        if (job.getExternalJobId() != null) {
            renderClient.cancel(job.getExternalJobId());
        }
        job.setStatus(RenderStatus.FAILED);
        job.setErrorMessage("Cancelled by user");
        renderJobRepository.save(job);

        moveProduction(job.getProject(), VideoStatus.NOT_RENDERED);
    }

    /** Locks the project a job belongs to before the job is read (lock order: project, then job). */
    private void lockProjectOfJob(String jobId) {
        scriptService.lockOrThrow(renderJobRepository.findProjectIdById(jobId)
            .orElseThrow(() -> ApiException.notFound("RenderJob", jobId)));
    }

    private RenderJob getOrThrow(String jobId) {
        return renderJobRepository.findById(jobId)
            .orElseThrow(() -> ApiException.notFound("RenderJob", jobId));
    }

    /**
     * Validates the render worker API key against the configured shared secret.
     * Uses constant-time comparison to prevent timing attacks.
     *
     * @throws ApiException 401 if the key is missing or blank
     * @throws ApiException 403 if the key does not match
     */
    private void validateRenderApiKey(String apiKey) {
        String expectedKey = properties.getRender().getApiKey();
        if (expectedKey == null || expectedKey.isBlank()) {
            log.error("RENDER_SERVICE_KEY is not configured — rejecting render callback");
            throw ApiException.unauthorized("Render API key is not configured on the server");
        }
        if (apiKey == null || apiKey.isBlank()) {
            throw ApiException.unauthorized("Missing X-Render-Api-Key header");
        }
        if (!java.security.MessageDigest.isEqual(
                expectedKey.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                apiKey.getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
            throw ApiException.forbidden("Invalid render API key");
        }
    }

    /**
     * Builds the STEMScript object the FullSTEMVideo composition takes as its
     * {@code script} prop — the same shape the Remotion Player previews in the
     * front end, so preview and render stay identical.
     */
    private Map<String, Object> toScriptProps(ClipProject project, List<Map<String, Object>> scenes) {
        return toScriptProps(project, scenes, VisualThemes.DEFAULT);
    }

    private Map<String, Object> toScriptProps(ClipProject project, List<Map<String, Object>> scenes, String theme) {
        List<Map<String, Object>> sceneProps = new ArrayList<>(scenes.size());
        int sourceFps = project.getFps() == null || project.getFps() <= 0 ? 30 : project.getFps();
        for (Map<String, Object> scene : scenes) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", scene.get("id"));
            payload.put("type", scene.get("type"));
            payload.put("title", scene.get("title"));
            payload.put("narration", scene.get("narration"));
            long frames = ((Number) scene.get("durationInFrames")).longValue();
            payload.put("durationInFrames", Math.toIntExact(Math.max(1, Math.round(frames * 30.0 / sourceFps))));
            scene.forEach(payload::putIfAbsent);
            sceneProps.add(payload);
        }

        Map<String, Object> script = new LinkedHashMap<>();
        script.put("id", project.getId());
        // Seeds the shared look of every clip of the workspace (FE flat/variation.ts).
        // The studio player shows a theme by suffixing the workspace seed ("<id>::cyber",
        // ProducerStudio); the render does the same so the MP4 matches the preview.
        String workspaceId = project.getWorkspace() == null ? null : project.getWorkspace().getId();
        boolean themed = theme != null && !VisualThemes.DEFAULT.equals(theme);
        script.put("workspaceId", workspaceId != null && themed ? workspaceId + "::" + theme : workspaceId);
        script.put("visualTheme", theme == null ? VisualThemes.DEFAULT : theme);
        script.put("title", project.getTitle());
        script.put("subject", project.getSubject().name());
        script.put("gradeLevel", project.getGradeLevel());
        script.put("totalDurationSeconds", project.getTotalDurationSeconds());
        script.put("scriptStatus", project.getScriptStatus().name());
        script.put("videoStatus", project.getVideoStatus().name());
        script.put("fps", 30);
        script.put("scenes", sceneProps);
        script.put("createdAt", String.valueOf(project.getCreatedAt()));
        return script;
    }

    /** The props a job was sent; jobs from before V19 are rebuilt from their script version. */
    private Map<String, Object> propsOf(RenderJob job) {
        if (job.getInputProps() != null) {
            try {
                return objectMapper.readValue(job.getInputProps(), new TypeReference<Map<String, Object>>() {});
            } catch (Exception ex) {
                throw new IllegalStateException("Render job " + job.getId() + " has unreadable input props", ex);
            }
        }
        return toScriptProps(job.getProject(), compositionService.scriptScenes(job.getScriptVersion()));
    }

    private String writeProps(Map<String, Object> props) {
        try {
            return objectMapper.writeValueAsString(props);
        } catch (Exception ex) {
            throw new IllegalStateException("Render props could not be serialised", ex);
        }
    }
}
