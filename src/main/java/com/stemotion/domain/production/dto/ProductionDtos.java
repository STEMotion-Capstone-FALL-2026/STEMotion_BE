package com.stemotion.domain.production.dto;

import com.stemotion.core.enums.StemEnums.PublishTarget;
import com.stemotion.core.enums.StemEnums.RenderStatus;
import com.stemotion.domain.production.entity.PublishRecord;
import com.stemotion.domain.production.entity.RemotionTemplate;
import com.stemotion.domain.production.entity.RenderJob;
import com.stemotion.domain.script.dto.SceneDtos.SceneRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class ProductionDtos {

    private ProductionDtos() {}

    // ----------------------------------------------------------------- render

    public record StartRenderRequest(
        String resolution,
        Integer fps,
        String ttsVoice
    ) {}

    public record RenderJobResponse(
        String jobId,
        String projectId,
        RenderStatus status,
        Integer progress,
        String stage,
        String videoUrl,
        String errorMessage,
        Integer estimatedSeconds,
        LocalDateTime createdAt,
        /** Script version the clip was rendered from, so re-renders can be compared. */
        Integer scriptVersionNo,
        /** Composition version rendered; null when rendered straight from the script. */
        Integer compositionRevision
    ) {
        public static RenderJobResponse from(RenderJob job, Integer estimatedSeconds) {
            return from(job, estimatedSeconds, null);
        }

        public static RenderJobResponse from(RenderJob job, Integer estimatedSeconds, Integer scriptVersionNo) {
            return new RenderJobResponse(
                job.getId(),
                job.getProject().getId(),
                job.getStatus(),
                job.getProgress(),
                job.getStage(),
                job.getVideoUrl(),
                job.getErrorMessage(),
                estimatedSeconds,
                job.getCreatedAt(),
                scriptVersionNo,
                job.getCompositionRevision()
            );
        }
    }

    // ------------------------------------------------------------ composition

    /**
     * The producer's draft of an approved script. {@code revision} 0 means
     * nothing has been saved yet and the scenes are the approved script's.
     */
    public record CompositionResponse(
        String projectId,
        Integer scriptVersionNo,
        Integer revision,
        boolean editable,
        /** Why the draft cannot change right now; null when editable. */
        String lockedReason,
        List<Map<String, Object>> scenes,
        LocalDateTime updatedAt,
        String updatedByName,
        String visualTheme
    ) {}

    public record UpdateCompositionRequest(
        /** The revision the edit started from; a different current revision is a conflict. */
        @NotNull(message = "baseRevision is required")
        @Min(value = 0, message = "baseRevision must not be negative")
        Integer baseRevision,

        @NotEmpty(message = "scenes are required")
        List<@Valid SceneRequest> scenes,

        /** default, cyber, emerald, sunset or academic; null keeps the current theme. */
        String visualTheme
    ) {
        public UpdateCompositionRequest(Integer baseRevision, List<SceneRequest> scenes) {
            this(baseRevision, scenes, null);
        }
    }

    /**
     * Measure scene durations from real TTS audio (BE-P0-2). For a production composition the
     * revision the studio shows is required, as for a save.
     */
    public record SyncDurationsRequest(Integer baseRevision) {}

    /**
     * target SCRIPT (a draft's scene rows were updated; revision is the new draftRevision) or
     * COMPOSITION (a new revision was saved);
     * scenes carry id, durationInFrames and, when Whisper ran, captionWords.
     */
    public record SyncDurationsResponse(
        String target,
        Integer revision,
        Integer totalDurationSeconds,
        List<Map<String, Object>> scenes,
        com.fasterxml.jackson.databind.JsonNode captionSync
    ) {}

    /** Progress pushed back by the Node render worker. */
    public record RenderCallbackRequest(
        @NotBlank(message = "jobId is required")
        String jobId,
        RenderStatus status,
        Integer progress,
        String stage,
        String videoUrl,
        String errorMessage,
        /** Caption/audio sync summary from Whisper alignment, sent with COMPLETED. */
        com.fasterxml.jackson.databind.JsonNode captionSync,
        com.fasterxml.jackson.databind.JsonNode artifactManifest,
        /** The finished MP4 as the worker read it, sent with COMPLETED; null from an older worker. */
        RenderedFile file
    ) {
        public RenderCallbackRequest(String jobId, RenderStatus status, Integer progress, String stage,
                                     String videoUrl, String errorMessage, com.fasterxml.jackson.databind.JsonNode captionSync,
                                     com.fasterxml.jackson.databind.JsonNode artifactManifest) {
            this(jobId, status, progress, stage, videoUrl, errorMessage, captionSync, artifactManifest, null);
        }
        public RenderCallbackRequest(String jobId, RenderStatus status, Integer progress, String stage,
                                     String videoUrl, String errorMessage, com.fasterxml.jackson.databind.JsonNode captionSync) {
            this(jobId,status,progress,stage,videoUrl,errorMessage,captionSync,null);
        }
        public RenderCallbackRequest(String jobId, RenderStatus status, Integer progress, String stage,
                                     String videoUrl, String errorMessage) {
            this(jobId, status, progress, stage, videoUrl, errorMessage, null, null);
        }
    }

    /** Figures the render worker measured on the file; any of them may be missing. */
    public record RenderedFile(Long sizeBytes, Integer width, Integer height, Double fps, Double durationSec) {}

    /** A clip's file as people see it before downloading, reviewing or publishing it. */
    public record ClipFile(String name, Long sizeBytes, Integer durationSec, Integer width, Integer height, Integer fps) {}

    // ---------------------------------------------------------------- publish

    public record PublishRequest(
        @NotEmpty(message = "at least one target is required")
        List<PublishTarget> targets,

        @NotBlank(message = "title is required")
        String title,

        String description,
        Boolean legacyUnverifiedAcknowledged,
        ArtifactExpectation artifactExpectation,
        String idempotencyKey,
        List<String> tags,
        String privacyStatus,
        Boolean selfDeclaredMadeForKids
    ) {
        public PublishRequest(List<PublishTarget> targets, String title, String description) {
            this(targets, title, description, null, null, null, null, null, null);
        }
        public PublishRequest(List<PublishTarget> targets, String title, String description,
                              Boolean legacyUnverifiedAcknowledged, ArtifactExpectation artifactExpectation, String idempotencyKey) {
            this(targets, title, description, legacyUnverifiedAcknowledged, artifactExpectation, idempotencyKey, null, null, null);
        }
    }
    public record ArtifactExpectation(String clipId,String jobId,String snapshotId,String inputHash) {}

    /**
     * What a clip is: the lesson, the render behind the video the project shows now, and where it
     * was published. Render fields are null before the first completed render; fileSizeBytes is
     * null for an older clip whose size the worker has not told us yet.
     */
    public record VideoMetadataResponse(
        String projectId,
        String title,
        String subject,
        String gradeLevel,
        String videoStatus,
        String fileName,
        Integer durationSec,
        Integer width,
        Integer height,
        Integer fps,
        Long fileSizeBytes,
        LocalDateTime renderedAt,
        Integer renderSeconds,
        /** 1 for the project's first render job, counting failed and cancelled ones. */
        Integer renderAttempt,
        String renderedByName,
        Integer scriptVersionNo,
        Integer compositionRevision,
        String youtubeStatus,
        String youtubeUrl,
        LocalDateTime youtubePublishedAt,
        LocalDateTime libraryPublishedAt
    ) {}

    /**
     * Live progress of a YouTube upload running on the server, counted in bytes. phase is one of
     * QUEUED, FETCHING_VIDEO (reading the MP4 from the render worker), STARTING, SENDING (to
     * YouTube) and PROCESSING (sent, waiting for YouTube). bytesTotal and percent are null while
     * the size is unknown. Present only while the upload runs; null otherwise.
     */
    public record UploadProgress(String phase, long bytesDone, Long bytesTotal, Integer percent) {}

    /**
     * One publication of a clip. withdrawnAt, withdrawnByName and withdrawReason are set once the clip
     * was withdrawn (BR-NEW-E), from the withdrawal event in the project history; null otherwise.
     * uploadProgress is the live progress of the YouTube upload while it runs; null otherwise.
     */
    public record PublishResponse(
        String id,
        String projectId,
        String lmsEmbedCode,
        String youtubeUrl,
        LocalDateTime publishedAt,
        String uploadStatus,
        String uploadError,
        String externalId,
        LocalDateTime withdrawnAt,
        String withdrawnByName,
        String withdrawReason,
        UploadProgress uploadProgress
    ) {
        public PublishResponse(String id, String projectId, String lmsEmbedCode, String youtubeUrl,
                               LocalDateTime publishedAt, String uploadStatus, String uploadError, String externalId) {
            this(id, projectId, lmsEmbedCode, youtubeUrl, publishedAt, uploadStatus, uploadError, externalId, null, null, null, null);
        }

        public PublishResponse(String id, String projectId, String lmsEmbedCode, String youtubeUrl,
                               LocalDateTime publishedAt, String uploadStatus, String uploadError, String externalId,
                               LocalDateTime withdrawnAt, String withdrawnByName, String withdrawReason) {
            this(id, projectId, lmsEmbedCode, youtubeUrl, publishedAt, uploadStatus, uploadError, externalId,
                withdrawnAt, withdrawnByName, withdrawReason, null);
        }

        /** The same record with the live progress of its YouTube upload. */
        public PublishResponse withUploadProgress(UploadProgress progress) {
            return new PublishResponse(id, projectId, lmsEmbedCode, youtubeUrl, publishedAt, uploadStatus, uploadError, externalId,
                withdrawnAt, withdrawnByName, withdrawReason, progress);
        }

        public static PublishResponse from(PublishRecord record) {
            return from(record, null);
        }

        public static PublishResponse from(PublishRecord record, com.stemotion.domain.production.entity.Publication youtubePub) {
            String uploadStatus = youtubePub != null ? youtubePub.getUploadStatus() : null;
            String uploadError = youtubePub != null ? youtubePub.getUploadError() : null;
            String externalId = youtubePub != null ? youtubePub.getExternalId() : null;
            String ytUrl = (youtubePub != null && youtubePub.getExternalUrl() != null)
                    ? youtubePub.getExternalUrl() : record.getYoutubeUrl();

            return new PublishResponse(
                record.getId(),
                record.getProject().getId(),
                record.getLmsEmbedCode(),
                ytUrl,
                record.getCreatedAt(),
                uploadStatus,
                uploadError,
                externalId
            );
        }

        /** BR-NEW-E: the same record without its LMS embed code, for a withdrawn clip. */
        public PublishResponse withoutEmbedCode() {
            return new PublishResponse(id, projectId, null, youtubeUrl, publishedAt, uploadStatus, uploadError, externalId,
                withdrawnAt, withdrawnByName, withdrawReason, uploadProgress);
        }

        /** BR-NEW-E: the same record with who withdrew the clip, when and why. */
        public PublishResponse withWithdrawal(LocalDateTime at, String byName, String reason) {
            return new PublishResponse(id, projectId, lmsEmbedCode, youtubeUrl, publishedAt, uploadStatus, uploadError, externalId,
                at, byName, reason, uploadProgress);
        }

        public static PublishResponse from(com.stemotion.domain.production.entity.Publication pub) {
            return new PublishResponse(
                pub.getId(),
                pub.getProject().getId(),
                null,
                pub.getExternalUrl(),
                pub.getPublishedAt(),
                pub.getUploadStatus(),
                pub.getUploadError(),
                pub.getExternalId()
            );
        }
    }

    // ------------------------------------------------------------- withdrawal

    /** BR-NEW-E: the reason is required; the service answers 400 WITHDRAW_REASON_REQUIRED without it. */
    public record WithdrawRequest(String reason) {}

    /**
     * One publication after the withdrawal. manualActionRequired: a YouTube video is still public
     * (or may still appear from an upload in flight) because setting it to private failed; the
     * reason is in uploadError. reconnectRequired: the channel must be connected again (with the
     * youtube.force-ssl scope) before the app can hide the video.
     */
    public record WithdrawnPublication(
        String platform,
        String uploadStatus,
        String externalUrl,
        boolean manualActionRequired,
        String uploadError,
        boolean reconnectRequired
    ) {}

    /**
     * BR-NEW-E: what became of one rendered file of a withdrawn clip on the render worker. outcome:
     * BLOCKED (moved out of the served folder), NOT_FOUND (not served by the worker), SHARED (kept:
     * another clip that is not withdrawn uses it), EXTERNAL (not a worker file, e.g. object storage),
     * NOT_CONFIGURED or FAILED (still served; try again).
     */
    public record VideoFileResult(String file, String outcome) {}

    /**
     * BR-NEW-E: the effects of a withdrawal outside the database, applied after it commits and
     * again on request. videoFilesSettled: no file is left to retry (none NOT_CONFIGURED or FAILED);
     * SHARED and EXTERNAL files are reported, not retried.
     */
    public record WithdrawalEffects(
        String projectId,
        boolean videoFilesSettled,
        List<VideoFileResult> videoFiles,
        List<WithdrawnPublication> publications
    ) {}

    public record WithdrawResponse(
        String projectId,
        com.stemotion.core.enums.StemEnums.VideoStatus videoStatus,
        LocalDateTime withdrawnAt,
        String reason,
        List<WithdrawnPublication> publications,
        Boolean videoFilesSettled,
        List<VideoFileResult> videoFiles
    ) {
        public WithdrawResponse(String projectId, com.stemotion.core.enums.StemEnums.VideoStatus videoStatus,
                                LocalDateTime withdrawnAt, String reason, List<WithdrawnPublication> publications) {
            this(projectId, videoStatus, withdrawnAt, reason, publications, null, null);
        }

        /** The withdrawal with its effects applied: publications as they stand afterwards. */
        public WithdrawResponse withEffects(WithdrawalEffects effects) {
            return new WithdrawResponse(projectId, videoStatus, withdrawnAt, reason, effects.publications(),
                effects.videoFilesSettled(), effects.videoFiles());
        }
    }

    // --------------------------------------------------------------- template

    public record TemplateRequest(
        @NotBlank(message = "name is required")
        String name,
        String category,
        String propsSchema,
        String previewUrl,
        Boolean isActive,
        String subject,
        String assetPack,
        String slots,
        /** StemSubject names (Math, Physics, Chemistry, Biology, ComputerScience); null keeps the current list. */
        List<String> recommendedSubjects,
        /** One of the visual themes; null keeps the current one, "" clears it. */
        String defaultVisualTheme
    ) {
        public TemplateRequest(String name, String category, String propsSchema, String previewUrl, Boolean isActive,
                               String subject, String assetPack, String slots) {
            this(name, category, propsSchema, previewUrl, isActive, subject, assetPack, slots, null, null);
        }
    }

    public record TemplateResponse(
        String id,
        String name,
        String category,
        String propsSchema,
        String previewUrl,
        Boolean isActive,
        String subject,
        String assetPack,
        String slots,
        List<String> recommendedSubjects,
        String defaultVisualTheme
    ) {
        private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

        private static List<String> subjects(String json) {
            try {
                return json == null ? List.of() : JSON.readValue(json, new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
            } catch (Exception ex) {
                return List.of();
            }
        }

        public static TemplateResponse from(RemotionTemplate template) {
            return new TemplateResponse(
                template.getId(),
                template.getName(),
                template.getCategory(),
                template.getPropsSchema(),
                template.getPreviewUrl(),
                template.getIsActive(),
                template.getSubject(),
                template.getAssetPack(),
                template.getSlots(),
                subjects(template.getRecommendedSubjects()),
                template.getDefaultVisualTheme()
            );
        }
    }
}
