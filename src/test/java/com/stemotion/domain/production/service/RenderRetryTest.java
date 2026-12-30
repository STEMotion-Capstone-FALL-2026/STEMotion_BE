package com.stemotion.domain.production.service;

import com.stemotion.core.enums.StemEnums.RenderResolution;
import com.stemotion.core.enums.StemEnums.RenderStatus;
import com.stemotion.core.enums.StemEnums.ScriptStatus;
import com.stemotion.core.enums.StemEnums.StemSubject;
import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.service.AuthService;
import com.stemotion.domain.production.dto.ProductionDtos.RenderCallbackRequest;
import com.stemotion.domain.production.entity.RenderJob;
import com.stemotion.domain.production.repository.RenderJobRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.script.entity.ScriptVersion;
import com.stemotion.domain.script.service.ScriptService;
import com.stemotion.integration.client.RenderServiceClient;
import com.stemotion.integration.config.IntegrationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The proposal allows a failed render three attempts before anyone is alerted,
 * so a transient worker crash must requeue itself rather than wait for a human.
 */
class RenderRetryTest {

    private static final String RENDER_KEY = "test-render-key";

    private RenderJobRepository renderJobRepository;
    private ClipProjectRepository projectRepository;
    private ScriptService scriptService;
    private RenderServiceClient renderClient;
    private CompositionService compositionService;
    private IntegrationProperties properties;
    private RenderService renderService;

    private ClipProject project;

    @BeforeEach
    void setUp() {
        renderJobRepository = mock(RenderJobRepository.class);
        projectRepository = mock(ClipProjectRepository.class);
        scriptService = mock(ScriptService.class);
        renderClient = mock(RenderServiceClient.class);
        compositionService = mock(CompositionService.class);
        properties = new IntegrationProperties();
        properties.getRender().setMaxAttempts(3);
        // The callback is now authenticated with the shared render key.
        properties.getRender().setApiKey(RENDER_KEY);

        renderService = new RenderService(
            renderJobRepository,
            projectRepository,
            scriptService,
            compositionService,
            new com.fasterxml.jackson.databind.ObjectMapper(),
            renderClient,
            mock(AuthService.class),
            properties,
            mock(ClipArtifactService.class)
        );

        project = ClipProject.builder()
            .title("Dinh ly Vi-et")
            .subject(StemSubject.Math)
            .fps(30)
            .scriptStatus(ScriptStatus.APPROVED)
            .videoStatus(VideoStatus.RENDERING)
            .build();
        project.setId("project-1");

        when(compositionService.scriptScenes(any())).thenReturn(List.of());
        when(renderJobRepository.save(any(RenderJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(renderClient.enqueue(anyString(), anyString(), any(), anyInt(), anyInt(), anyInt(), any()))
            .thenReturn(new RenderServiceClient.EnqueueResult("external-2", 45));
    }

    private RenderJob failingJobOnAttempt(int attempt) {
        RenderJob job = RenderJob.builder()
            .project(project)
            .scriptVersion(new ScriptVersion())
            .status(RenderStatus.PROCESSING)
            .progress(40)
            .resolution(RenderResolution.RES_1080P)
            .fps(30)
            .attemptCount(attempt)
            .build();
        job.setId("job-1");
        when(renderJobRepository.findById("job-1")).thenReturn(Optional.of(job));
        when(renderJobRepository.findProjectIdById("job-1")).thenReturn(Optional.of("project-1"));
        return job;
    }

    @Test
    @DisplayName("BR-NEW-E: a withdrawn clip is never rendered again")
    void aWithdrawnClipIsNotRenderedAgain() {
        project.setVideoStatus(VideoStatus.WITHDRAWN);
        when(scriptService.lockOrThrow("project-1")).thenReturn(project);
        assertThatThrownBy(() -> renderService.start("project-1",
            new com.stemotion.domain.production.dto.ProductionDtos.StartRenderRequest(null, null, null), "producer"))
            .isInstanceOfSatisfying(ApiException.class, ex -> {
                assertThat(ex.getStatus().value()).isEqualTo(409);
                assertThat(ex.getCode()).isEqualTo(PublicationWithdrawalService.WITHDRAWN);
            });
        org.mockito.Mockito.verifyNoInteractions(renderClient);
        verify(renderJobRepository, never()).save(any(RenderJob.class));
    }

    private RenderCallbackRequest failureCallback() {
        return new RenderCallbackRequest("job-1", RenderStatus.FAILED, 40, "Crashed", null, "Chromium died");
    }

    @Test
    void completionReplayCannotUndoVideoApproval() {
        var job = failingJobOnAttempt(1);
        job.setStatus(RenderStatus.COMPLETED);
        job.setProgress(100);
        job.setVideoUrl("https://storage.example/clip.mp4");
        project.setVideoStatus(VideoStatus.APPROVED);
        renderService.applyCallback(RENDER_KEY, new RenderCallbackRequest(
            "job-1", RenderStatus.COMPLETED, 100, "Done", "https://storage.example/clip.mp4", null));
        renderService.applyCallback(RENDER_KEY, new RenderCallbackRequest(
            "job-1", RenderStatus.PROCESSING, 20, "Late progress", null, null));
        assertThat(job.getStatus()).isEqualTo(RenderStatus.COMPLETED);
        assertThat(job.getProgress()).isEqualTo(100);
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.APPROVED);
        verify(projectRepository, never()).save(any());
    }

    @Test
    void cancelledJobIgnoresLateWorkerCompletion() {
        var job = failingJobOnAttempt(1);
        job.setStatus(RenderStatus.FAILED);
        job.setErrorMessage("Cancelled by user");
        project.setVideoStatus(VideoStatus.NOT_RENDERED);
        renderService.applyCallback(RENDER_KEY, new RenderCallbackRequest(
            "job-1", RenderStatus.COMPLETED, 100, "Done", "https://storage.example/clip.mp4", null));
        assertThat(job.getStatus()).isEqualTo(RenderStatus.FAILED);
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.NOT_RENDERED);
        verify(projectRepository, never()).save(any());
    }

    @Test
    @DisplayName("a first failure is requeued automatically")
    void requeuesOnFirstFailure() {
        RenderJob job = failingJobOnAttempt(1);

        renderService.applyCallback(RENDER_KEY, failureCallback());

        verify(renderClient).enqueue(anyString(), anyString(), any(), anyInt(), anyInt(), anyInt(), any());
        assertThat(job.getAttemptCount()).isEqualTo(2);
        assertThat(job.getStatus()).isEqualTo(RenderStatus.QUEUED);
        assertThat(job.getProgress()).isZero();
    }

    @Test
    @DisplayName("the project stays in production while a retry is queued")
    void keepsProjectRenderingBetweenAttempts() {
        failingJobOnAttempt(1);

        renderService.applyCallback(RENDER_KEY, failureCallback());

        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.RENDERING);
    }

    @Test
    @DisplayName("the retry stage tells the producer which attempt is running")
    void labelsTheAttempt() {
        RenderJob job = failingJobOnAttempt(2);

        renderService.applyCallback(RENDER_KEY, failureCallback());

        assertThat(job.getStage()).isEqualTo("Thử lại lần 3/3");
    }

    @Test
    @DisplayName("the attempt budget is not exceeded")
    void stopsAtTheAttemptBudget() {
        RenderJob job = failingJobOnAttempt(3);

        renderService.applyCallback(RENDER_KEY, failureCallback());

        verify(renderClient, never()).enqueue(anyString(), anyString(), any(), anyInt(), anyInt(), anyInt(), any());
        assertThat(job.getStatus()).isEqualTo(RenderStatus.FAILED);
        assertThat(job.getAttemptCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("after the last attempt the clip falls back to not rendered")
    void releasesProjectAfterFinalFailure() {
        failingJobOnAttempt(3);

        renderService.applyCallback(RENDER_KEY, failureCallback());

        ArgumentCaptor<ClipProject> saved = ArgumentCaptor.forClass(ClipProject.class);
        verify(projectRepository).save(saved.capture());
        assertThat(saved.getValue().getVideoStatus()).isEqualTo(VideoStatus.NOT_RENDERED);
    }

    @Test
    @DisplayName("an unreachable render service does not spin on retries")
    void doesNotSpinWhenRequeueFails() {
        RenderJob job = failingJobOnAttempt(1);
        when(renderClient.enqueue(anyString(), anyString(), any(), anyInt(), anyInt(), anyInt(), any()))
            .thenThrow(new RuntimeException("connection refused"));

        renderService.applyCallback(RENDER_KEY, failureCallback());

        assertThat(job.getAttemptCount()).isEqualTo(2);
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.NOT_RENDERED);
        assertThat(job.getErrorMessage()).contains("retry failed");
    }

    @Test
    @DisplayName("a completed render is never retried")
    void completedRenderIsNotRetried() {
        RenderJob job = failingJobOnAttempt(1);
        job.setStatus(RenderStatus.PROCESSING);

        renderService.applyCallback(
            RENDER_KEY,
            new RenderCallbackRequest("job-1", RenderStatus.COMPLETED, 100, "Done", "http://x/v.mp4", null)
        );

        verify(renderClient, never()).enqueue(anyString(), anyString(), any(), anyInt(), anyInt(), anyInt(), any());
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.IN_QA);
        assertThat(project.getVideoUrl()).isEqualTo("http://x/v.mp4");
    }

    @Test
    @DisplayName("a callback without the shared key is rejected")
    void rejectsMissingApiKey() {
        failingJobOnAttempt(1);

        assertThatThrownBy(() -> renderService.applyCallback(null, failureCallback()))
            .isInstanceOf(ApiException.class);
        verify(renderClient, never()).enqueue(anyString(), anyString(), any(), anyInt(), anyInt(), anyInt(), any());
    }

    @Test
    @DisplayName("a callback with the wrong key is rejected")
    void rejectsWrongApiKey() {
        failingJobOnAttempt(1);

        assertThatThrownBy(() -> renderService.applyCallback("not-the-key", failureCallback()))
            .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("a job from before compositions is rebuilt from its script version on retry")
    void rebuildsLegacyPayloadOnRetry() {
        failingJobOnAttempt(1);

        renderService.applyCallback(RENDER_KEY, failureCallback());

        verify(compositionService).scriptScenes(any());
        ArgumentCaptor<Map<String, Object>> props = ArgumentCaptor.forClass(Map.class);
        verify(renderClient).enqueue(
            anyString(), anyString(), props.capture(), anyInt(), anyInt(), anyInt(), any()
        );
        assertThat(props.getValue()).containsKey("scenes");
    }

    @Test
    @DisplayName("a retry renders the same composition version the job was sent (proposal: idempotent per version)")
    void retrySendsTheSameCompositionVersion() {
        RenderJob job = failingJobOnAttempt(1);
        job.setCompositionRevision(4);
        job.setInputProps("{\"id\":\"project-1\",\"scenes\":[{\"id\":\"s1\",\"title\":\"Revision 4\"}]}");

        renderService.applyCallback(RENDER_KEY, failureCallback());

        verify(compositionService, never()).scriptScenes(any());
        verify(compositionService, never()).renderInput(any());
        ArgumentCaptor<Map<String, Object>> props = ArgumentCaptor.forClass(Map.class);
        verify(renderClient).enqueue(
            anyString(), anyString(), props.capture(), anyInt(), anyInt(), anyInt(), any()
        );
        assertThat(props.getValue().get("scenes").toString()).contains("Revision 4");
        assertThat(job.getCompositionRevision()).isEqualTo(4);
    }

    @Test
    @DisplayName("a finished render tells the producers; a retried failure tells nobody yet, the last one does")
    void renderOutcomesAreAnnounced() {
        var notices = mock(com.stemotion.domain.notification.InAppNotificationService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(renderService, "notices", notices);
        var announced = org.mockito.ArgumentCaptor.forClass(com.stemotion.domain.notification.InAppNotice.class);

        failingJobOnAttempt(1);
        renderService.applyCallback(RENDER_KEY, failureCallback());
        verify(notices, never()).announce(any());

        failingJobOnAttempt(3);
        renderService.applyCallback(RENDER_KEY, failureCallback());
        verify(notices).announce(announced.capture());
        assertThat(announced.getValue().type()).isEqualTo("RENDER_FAILED");
        assertThat(announced.getValue().body()).contains("Chromium died");

        org.mockito.Mockito.clearInvocations(notices);
        failingJobOnAttempt(1);
        renderService.applyCallback(RENDER_KEY, new RenderCallbackRequest(
            "job-1", RenderStatus.COMPLETED, 100, "Done", "https://storage.example/clip.mp4", null));
        // The clip goes to review by itself, so the reviewer is told as if it had been submitted.
        var completed = org.mockito.ArgumentCaptor.forClass(com.stemotion.domain.notification.InAppNotice.class);
        verify(notices, times(2)).announce(completed.capture());
        assertThat(completed.getAllValues()).extracting(com.stemotion.domain.notification.InAppNotice::type)
            .containsExactly("RENDER_COMPLETED", "CLIP_SUBMITTED");
        assertThat(completed.getAllValues()).allSatisfy(n -> assertThat(n.projectId()).isEqualTo("project-1"));
        assertThat(completed.getAllValues().get(1).roles())
            .containsExactly(com.stemotion.domain.workspace.entity.WorkspaceRole.REVIEWER);
    }

    @Test
    @DisplayName("manual retry works outside the 3-attempt automatic budget even when clip is APPROVED")
    void manualRetryWorksAfterAutomaticBudgetExhaustedOnApprovedClip() {
        project.setVideoStatus(VideoStatus.APPROVED);
        when(scriptService.lockOrThrow("project-1")).thenReturn(project);
        RenderJob exhausted = failingJobOnAttempt(3);
        exhausted.setStatus(RenderStatus.FAILED);
        exhausted.setCompositionRevision(2);
        exhausted.setInputProps("{\"id\":\"project-1\",\"scenes\":[{\"id\":\"s1\",\"title\":\"Approved Rev 2\"}]}");
        when(renderJobRepository.save(any(RenderJob.class))).thenAnswer(inv -> {
            RenderJob saved = inv.getArgument(0);
            if (saved.getId() == null) saved.setId("job-manual-retry");
            when(renderJobRepository.findById("job-manual-retry")).thenReturn(Optional.of(saved));
            return saved;
        });

        var retried = renderService.retry("job-1", "producer-1");

        assertThat(retried.status()).isEqualTo(RenderStatus.QUEUED);
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.APPROVED);
    }
}
