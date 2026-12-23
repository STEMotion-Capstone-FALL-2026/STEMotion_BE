package com.stemotion.domain.production.service;

import com.stemotion.core.enums.StemEnums.*;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.production.entity.Clip;
import com.stemotion.domain.production.entity.Publication;
import com.stemotion.domain.production.entity.RenderJob;
import com.stemotion.domain.production.repository.ClipRepository;
import com.stemotion.domain.production.repository.PublicationRepository;
import com.stemotion.domain.production.repository.RenderJobRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.script.entity.ScriptVersion;
import com.stemotion.domain.script.service.ScriptService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class VideoMetadataServiceTest {
    private static final String VIDEO = "https://worker.example/videos/stem_p.mp4";

    private final ScriptService scripts = mock(ScriptService.class);
    private final RenderJobRepository jobs = mock(RenderJobRepository.class);
    private final ClipRepository clips = mock(ClipRepository.class);
    private final PublicationRepository publications = mock(PublicationRepository.class);
    private final RenderedVideoSize sizes = mock(RenderedVideoSize.class);
    private final VideoMetadataService service = new VideoMetadataService(scripts, jobs, clips, publications, sizes);
    private ClipProject project;

    @BeforeEach
    void setup() {
        project = ClipProject.builder().title("Định luật Ohm").subject(StemSubject.Physics).gradeLevel("9")
            .videoStatus(VideoStatus.PUBLISHED).videoUrl(VIDEO).totalDurationSeconds(120).build();
        project.setId("p");
        when(scripts.getOrThrow("p")).thenReturn(project);
    }

    private RenderJob job(String id, RenderStatus status, String url, LocalDateTime finished) {
        var version = new ScriptVersion();
        version.setVersionNo(3);
        var producer = new User();
        producer.setFullName("Producer A");
        var job = RenderJob.builder().project(project).scriptVersion(version).requestedBy(producer)
            .status(status).videoUrl(url).resolution(RenderResolution.RES_1080P).fps(30).compositionRevision(2).build();
        job.setId(id);
        job.setCreatedAt(finished.minusMinutes(4));
        job.setUpdatedAt(finished);
        return job;
    }

    @Test
    void describes_the_clip_the_project_currently_shows() {
        var finished = LocalDateTime.of(2026, 12, 11, 22, 0);
        var current = job("j2", RenderStatus.COMPLETED, VIDEO, finished);
        var older = job("j1", RenderStatus.FAILED, null, finished.minusHours(2));
        when(jobs.findByProjectIdOrderByCreatedAtDesc("p")).thenReturn(List.of(current, older));
        var clip = Clip.builder().renderJob(current).videoUrl(VIDEO).durationSec(134).build();
        when(clips.findByRenderJobId("j2")).thenReturn(Optional.of(clip));
        when(sizes.bytes(VIDEO)).thenReturn(19_293_798L);
        var youtube = Publication.builder().platform(Publication.Platform.YOUTUBE).uploadStatus("UPLOADED")
            .externalUrl("https://www.youtube.com/watch?v=abc").publishedAt(finished.plusMinutes(1)).build();
        when(publications.findByProjectIdAndPlatform("p", Publication.Platform.YOUTUBE)).thenReturn(Optional.of(youtube));

        var meta = service.describe("p");

        assertThat(meta.title()).isEqualTo("Định luật Ohm");
        assertThat(meta.subject()).isEqualTo("Physics");
        assertThat(meta.gradeLevel()).isEqualTo("9");
        assertThat(meta.durationSec()).isEqualTo(134);
        assertThat(meta.width()).isEqualTo(1920);
        assertThat(meta.height()).isEqualTo(1080);
        assertThat(meta.fps()).isEqualTo(30);
        assertThat(meta.fileName()).isEqualTo("Định luật Ohm.mp4");
        assertThat(meta.fileSizeBytes()).isEqualTo(19_293_798L);
        assertThat(clip.getFileSizeBytes()).as("kept for when the worker is off").isEqualTo(19_293_798L);
        assertThat(meta.renderedAt()).isEqualTo(finished);
        assertThat(meta.renderSeconds()).isEqualTo(240);
        assertThat(meta.renderAttempt()).isEqualTo(2);
        assertThat(meta.renderedByName()).isEqualTo("Producer A");
        assertThat(meta.scriptVersionNo()).isEqualTo(3);
        assertThat(meta.compositionRevision()).isEqualTo(2);
        assertThat(meta.youtubeStatus()).isEqualTo("UPLOADED");
        assertThat(meta.youtubeUrl()).isEqualTo("https://www.youtube.com/watch?v=abc");
        assertThat(meta.youtubePublishedAt()).isEqualTo(finished.plusMinutes(1));
        assertThat(meta.libraryPublishedAt()).isNull();
    }

    @Test
    void what_the_worker_measured_wins_over_what_was_asked_for() {
        var finished = LocalDateTime.of(2026, 12, 23, 9, 0);
        var current = job("j1", RenderStatus.COMPLETED, VIDEO, finished);
        when(jobs.findByProjectIdOrderByCreatedAtDesc("p")).thenReturn(List.of(current));
        when(clips.findByRenderJobId("j1")).thenReturn(Optional.of(Clip.builder().renderJob(current).videoUrl(VIDEO)
            .fileSizeBytes(5L).width(1280).height(720).fps(25).durationSec(61).build()));

        var meta = service.describe("p");

        assertThat(List.of(meta.width(), meta.height(), meta.fps(), meta.durationSec())).containsExactly(1280, 720, 25, 61);
        assertThat(meta.fileSizeBytes()).isEqualTo(5L);
        verifyNoInteractions(sizes);
    }

    @Test
    void the_download_name_is_the_title_with_the_extension_of_the_file() {
        assertThat(ClipFiles.name("Lực: ma sát / 8?", VIDEO)).isEqualTo("Lực ma sát 8.mp4");
        assertThat(ClipFiles.name(" ", "https://worker.example/videos/x.webm?token=1")).isEqualTo("STEMotion.webm");
        assertThat(ClipFiles.name("A", "https://worker.example/videos/x")).isEqualTo("A");
    }

    @Test
    void a_project_never_rendered_has_lesson_facts_only() {
        project.setVideoUrl(null);
        project.setVideoStatus(VideoStatus.NOT_RENDERED);
        when(jobs.findByProjectIdOrderByCreatedAtDesc("p")).thenReturn(List.of());

        var meta = service.describe("p");

        assertThat(meta.title()).isEqualTo("Định luật Ohm");
        assertThat(meta.durationSec()).isNull();
        assertThat(meta.width()).isNull();
        assertThat(meta.fileSizeBytes()).isNull();
        assertThat(meta.renderAttempt()).isNull();
        verifyNoInteractions(sizes);
    }

    @Test
    void an_unreachable_worker_leaves_the_size_empty() {
        var finished = LocalDateTime.of(2026, 12, 11, 22, 0);
        var current = job("j1", RenderStatus.COMPLETED, VIDEO, finished);
        when(jobs.findByProjectIdOrderByCreatedAtDesc("p")).thenReturn(List.of(current));
        when(clips.findByRenderJobId("j1")).thenReturn(Optional.empty());
        when(sizes.bytes(VIDEO)).thenReturn(null);

        var meta = service.describe("p");

        assertThat(meta.fileSizeBytes()).isNull();
        // No clip row: the project's own total stands in for the length.
        assertThat(meta.durationSec()).isEqualTo(120);
        assertThat(meta.renderAttempt()).isEqualTo(1);
    }
}
