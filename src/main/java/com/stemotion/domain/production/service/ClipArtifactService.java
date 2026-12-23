package com.stemotion.domain.production.service;

import com.stemotion.core.enums.StemEnums.RenderStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.production.entity.Clip;
import com.stemotion.domain.production.entity.RenderJob;
import com.stemotion.domain.production.repository.ClipRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.stemotion.domain.project.entity.ClipProject;

@Service
@RequiredArgsConstructor
public class ClipArtifactService {
    private final ClipRepository clipRepository;

    @Transactional
    public Clip recordCompleted(RenderJob job) {
        return recordCompleted(job, null);
    }

    /**
     * Records the clip of a completed render. The worker's caption/audio sync
     * summary (Whisper alignment) is kept in qa_report for pre-publish QA.
     */
    @Transactional
    public Clip recordCompleted(RenderJob job, com.fasterxml.jackson.databind.JsonNode captionSync) {
        return recordCompleted(job, captionSync, null);
    }

    @Transactional
    public Clip recordCompleted(RenderJob job, com.fasterxml.jackson.databind.JsonNode captionSync,
                                com.stemotion.domain.production.dto.ProductionDtos.RenderedFile file) {
        if (job.getStatus() != RenderStatus.COMPLETED
                || job.getVideoUrl() == null || job.getVideoUrl().isBlank()) {
            throw ApiException.badRequest("Only a completed render with a video URL creates a Clip");
        }
        return clipRepository.findByRenderJobId(job.getId()).map(existing -> {
            if (!existing.getVideoUrl().equals(job.getVideoUrl())) {
                throw ApiException.conflict("A completed render artifact cannot change its video URL");
            }
            return existing;
        }).orElseGet(() -> clipRepository.save(Clip.builder()
            .renderJob(job).videoUrl(job.getVideoUrl())
            .fileSizeBytes(file == null || file.sizeBytes() == null || file.sizeBytes() <= 0 ? null : file.sizeBytes())
            .width(file == null ? null : file.width())
            .height(file == null ? null : file.height())
            .fps(rounded(file == null ? null : file.fps()))
            .durationSec(rounded(file == null ? null : file.durationSec()))
            .qaReport(captionSync == null || captionSync.isNull() ? null
                : com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode()
                    .set("captionSync", captionSync).toString())
            .build()));
    }

    private static Integer rounded(Double value) {
        return value == null || !Double.isFinite(value) || value <= 0 ? null : Integer.valueOf((int) Math.max(1, Math.round(value)));
    }

    @Transactional(readOnly = true)
    public Clip requireCurrent(ClipProject project, String scriptVersionId) {
        return findCurrent(project, scriptVersionId).orElseThrow(() ->
            ApiException.conflict("No completed Clip matches the current script version and video URL"));
    }

    /** The project's current Clip, or empty when nothing has been rendered for this version yet. */
    @Transactional(readOnly = true)
    public java.util.Optional<Clip> findCurrent(ClipProject project, String scriptVersionId) {
        if (project.getVideoUrl() == null) return java.util.Optional.empty();
        var artifacts = clipRepository.findCurrentArtifacts(project.getId(), scriptVersionId, project.getVideoUrl());
        if (artifacts.isEmpty()) {
            return java.util.Optional.empty();
        }
        // Same URL from distinct jobs is ambiguous, not evidence of which artifact was reviewed.
        if (artifacts.size() != 1) {
            throw ApiException.conflict("Multiple Clip artifacts match this video; select an artifact explicitly");
        }
        return java.util.Optional.of(artifacts.get(0));
    }
}
