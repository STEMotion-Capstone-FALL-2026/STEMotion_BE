package com.stemotion.domain.production.service;

import com.stemotion.core.enums.StemEnums.ScriptStatus;
import com.stemotion.core.enums.StemEnums.StemSubject;
import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.domain.auth.service.AuthService;
import com.stemotion.domain.production.dto.ProductionDtos.StartRenderRequest;
import com.stemotion.domain.production.entity.RenderJob;
import com.stemotion.domain.production.repository.RenderJobRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.script.entity.ScriptVersion;
import com.stemotion.domain.script.service.ScriptService;
import com.stemotion.domain.stem.StemService;
import com.stemotion.domain.workspace.entity.Workspace;
import com.stemotion.integration.client.RenderServiceClient;
import com.stemotion.integration.config.IntegrationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** The render input carries the STEM brief text the video draws; the render never depends on it. */
class StemOverlayRenderTest {

    final RenderJobRepository jobs = mock(RenderJobRepository.class);
    final ScriptService scripts = mock(ScriptService.class);
    final CompositionService compositions = mock(CompositionService.class);
    final RenderServiceClient worker = mock(RenderServiceClient.class);
    final StemService stem = mock(StemService.class);
    final IntegrationProperties properties = new IntegrationProperties();
    final RenderService service = new RenderService(jobs, mock(ClipProjectRepository.class), scripts, compositions,
        new com.fasterxml.jackson.databind.ObjectMapper(), worker, mock(AuthService.class), properties,
        mock(ClipArtifactService.class));

    ClipProject project;
    ScriptVersion version;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "stemService", stem);
        Workspace workspace = Workspace.builder().name("Tổ Lý").build();
        workspace.setId("ws");
        project = ClipProject.builder().title("Ohm").subject(StemSubject.Physics).fps(30).workspace(workspace)
            .scriptStatus(ScriptStatus.APPROVED).videoStatus(VideoStatus.NOT_RENDERED).build();
        project.setId("project");
        version = new ScriptVersion();
        version.setId("v1");
        when(scripts.getOrThrow("project")).thenReturn(project);when(scripts.lockOrThrow("project")).thenReturn(project);
        when(scripts.currentVersion(project)).thenReturn(version);
        Map<String, Object> scene = new LinkedHashMap<>(Map.of("id", "s1", "type", "TITLE_HERO", "title", "Ohm",
            "narration", "N", "durationInFrames", 90));
        when(compositions.renderInput(version)).thenReturn(new CompositionService.RenderInput(null, null, List.of(scene)));
        when(jobs.save(any())).thenAnswer(i -> { RenderJob job = i.getArgument(0); if (job.getId() == null) job.setId("job"); return job; });
        when(worker.enqueue(anyString(), anyString(), anyMap(), anyInt(), anyInt(), anyInt(), any()))
            .thenReturn(new RenderServiceClient.EnqueueResult("external", 5));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> sentProps() {
        ArgumentCaptor<Map<String, Object>> props = ArgumentCaptor.forClass(Map.class);
        verify(worker).enqueue(eq("job"), anyString(), props.capture(), anyInt(), anyInt(), anyInt(), any());
        return props.getValue();
    }

    @Test
    @DisplayName("the worker receives the STEM overlay of the rendered version")
    void sendsOverlay() {
        Map<String, Object> overlay = Map.of("v", 1, "objectives", List.of("Giải thích định luật Ohm"));
        when(stem.videoOverlay(version)).thenReturn(overlay);
        service.start("project", new StartRenderRequest(null, null, null), "producer");
        assertThat(sentProps()).containsEntry("stem", overlay);
    }

    @Test
    @DisplayName("without a brief, or when reading it fails, the clip renders as before")
    void rendersWithoutOverlay() {
        when(stem.videoOverlay(version)).thenThrow(new IllegalStateException("bad brief"));
        service.start("project", new StartRenderRequest(null, null, null), "producer");
        assertThat(sentProps()).doesNotContainKey("stem").containsKey("scenes");
    }
}
