package com.stemotion.domain.production.service;

import com.stemotion.core.enums.StemEnums.RenderStatus;
import com.stemotion.domain.production.dto.ProductionDtos.ClipFile;
import com.stemotion.domain.production.dto.ProductionDtos.VideoMetadataResponse;
import com.stemotion.domain.production.entity.Clip;
import com.stemotion.domain.production.entity.Publication;
import com.stemotion.domain.production.entity.RenderJob;
import com.stemotion.domain.production.repository.ClipRepository;
import com.stemotion.domain.production.repository.PublicationRepository;
import com.stemotion.domain.production.repository.RenderJobRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.script.service.ScriptService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * What a clip is, gathered from what is already stored: the lesson (title, subject, grade), the
 * render that produced the video the project shows now, and where it was published.
 */
@Service
@RequiredArgsConstructor
public class VideoMetadataService {

    private final ScriptService scriptService;
    private final RenderJobRepository renderJobs;
    private final ClipRepository clips;
    private final PublicationRepository publications;
    private final RenderedVideoSize sizes;

    /** Not read-only: the size of an older clip is stored the first time the worker tells it. */
    @Transactional
    public VideoMetadataResponse describe(String projectId) {
        ClipProject project = scriptService.getOrThrow(projectId);
        List<RenderJob> jobs = renderJobs.findByProjectIdOrderByCreatedAtDesc(projectId);

        RenderJob job = null;
        Integer attempt = null;
        if (project.getVideoUrl() != null) {
            for (int i = 0; i < jobs.size(); i++) {
                RenderJob candidate = jobs.get(i);
                if (candidate.getStatus() == RenderStatus.COMPLETED && Objects.equals(candidate.getVideoUrl(), project.getVideoUrl())) {
                    job = candidate;
                    attempt = jobs.size() - i;
                    break;
                }
            }
        }

        ClipFile file = null;
        if (job != null) {
            Clip clip = clips.findByRenderJobId(job.getId())
                .orElseGet(() -> Clip.builder().videoUrl(project.getVideoUrl()).build());
            if (clip.getRenderJob() == null) clip.setRenderJob(job);
            if (clip.getFileSizeBytes() == null) clip.setFileSizeBytes(sizes.bytes(project.getVideoUrl()));
            file = ClipFiles.describe(project.getTitle(), clip, positive(project.getTotalDurationSeconds()));
        }

        Publication youtube = publications.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE).orElse(null);
        Publication library = publications.findByProjectIdAndPlatform(projectId, Publication.Platform.INTERNAL_LIBRARY).orElse(null);

        return new VideoMetadataResponse(
            project.getId(),
            project.getTitle(),
            project.getSubject() == null ? null : project.getSubject().name(),
            project.getGradeLevel(),
            project.getVideoStatus() == null ? null : project.getVideoStatus().name(),
            file == null ? null : file.name(),
            file == null ? null : file.durationSec(),
            file == null ? null : file.width(),
            file == null ? null : file.height(),
            file == null ? null : file.fps(),
            file == null ? null : file.sizeBytes(),
            job == null ? null : job.getUpdatedAt(),
            job == null || job.getCreatedAt() == null || job.getUpdatedAt() == null ? null
                : (int) Duration.between(job.getCreatedAt(), job.getUpdatedAt()).toSeconds(),
            attempt,
            job == null || job.getRequestedBy() == null ? null : job.getRequestedBy().getFullName(),
            job == null || job.getScriptVersion() == null ? null : job.getScriptVersion().getVersionNo(),
            job == null ? null : job.getCompositionRevision(),
            youtube == null ? null : youtube.getUploadStatus(),
            youtube == null ? null : youtube.getExternalUrl(),
            youtube == null ? null : youtube.getPublishedAt(),
            library == null ? null : library.getPublishedAt()
        );
    }

    private static Integer positive(Integer value) {
        return value == null || value <= 0 ? null : value;
    }
}
