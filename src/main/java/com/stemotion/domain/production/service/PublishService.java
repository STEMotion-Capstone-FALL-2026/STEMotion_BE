package com.stemotion.domain.production.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stemotion.core.enums.StemEnums.PublishTarget;
import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.service.AuthService;
import com.stemotion.domain.production.dto.ProductionDtos.PublishRequest;
import com.stemotion.domain.production.dto.ProductionDtos.PublishResponse;
import com.stemotion.domain.production.entity.Clip;
import com.stemotion.domain.production.entity.Publication;
import com.stemotion.domain.production.entity.PublishRecord;
import com.stemotion.domain.production.repository.PublicationRepository;
import com.stemotion.domain.production.repository.PublishRecordRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.review.dto.QaDtos.QaReport;
import com.stemotion.domain.review.service.ClipQaService;
import com.stemotion.domain.script.service.ScriptService;
import com.stemotion.domain.youtube.config.YoutubeProperties;
import com.stemotion.domain.youtube.repository.YoutubeChannelConnectionRepository;
import com.stemotion.domain.youtube.service.YoutubeUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Publishing an approved clip to the internal library and YouTube. A clip published to the library
 * only can still be sent to YouTube later (YouTube target alone).
 */
@Service
@RequiredArgsConstructor
public class PublishService {

    private final PublishRecordRepository publishRepository;
    private final ClipProjectRepository projectRepository;
    private final ScriptService scriptService;
    private final AuthService authService;
    private final ClipQaService clipQaService;
    private final PublicationRepository publicationRepository;
    private final ClipArtifactService clipArtifactService;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private com.stemotion.domain.stem.StemArtifactService stemArtifacts;
    @Autowired(required = false)
    private com.stemotion.domain.notification.InAppNotificationService notices;
    @Autowired(required = false)
    private com.stemotion.domain.stem.StemService stem;
    @Autowired(required = false)
    private YoutubeProperties youtubeProperties;
    @Autowired(required = false)
    private YoutubeChannelConnectionRepository youtubeConnectionRepository;
    @Autowired(required = false)
    private YoutubeUploadService youtubeUploadService;
    @Autowired(required = false)
    private com.stemotion.domain.collab.service.ContributionService contributions;
    @Autowired(required = false)
    private com.stemotion.domain.project.repository.StatusHistoryRepository statusHistories;

    @Transactional(readOnly = true)
    public List<PublishResponse> findByProject(String projectId) {
        ClipProject project = scriptService.getOrThrow(projectId);
        Optional<Publication> ytPub = publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE);
        // BR-NEW-E: a withdrawn clip hands out no LMS embed code any more.
        boolean withdrawn = project.getVideoStatus() == VideoStatus.WITHDRAWN;
        var withdrawal = withdrawn ? latestWithdrawal(projectId) : Optional.<com.stemotion.domain.project.entity.StatusHistory>empty();
        var progress = uploadProgress(ytPub.orElse(null));
        return publishRepository.findByProjectIdOrderByCreatedAtDesc(projectId)
            .stream()
            .map(record -> PublishResponse.from(record, ytPub.orElse(null)))
            .map(response -> progress == null ? response : response.withUploadProgress(progress))
            .map(response -> withdrawn ? response.withoutEmbedCode() : response)
            .map(response -> withdrawal.map(event -> response.withWithdrawal(event.getCreatedAt(),
                event.getChangedBy() == null ? null : event.getChangedBy().getFullName(), event.getReason())).orElse(response))
            .toList();
    }

    /** Live byte progress of the YouTube upload while it is PENDING or UPLOADING on this server; null otherwise. */
    private com.stemotion.domain.production.dto.ProductionDtos.UploadProgress uploadProgress(Publication ytPub) {
        if (ytPub == null || youtubeUploadService == null
            || !("PENDING".equals(ytPub.getUploadStatus()) || "UPLOADING".equals(ytPub.getUploadStatus()))) {
            return null;
        }
        return youtubeUploadService.progressOf(ytPub.getId())
            .map(s -> new com.stemotion.domain.production.dto.ProductionDtos.UploadProgress(
                s.phase().name(), s.bytesDone(), s.bytesTotal(), s.percent()))
            .orElse(null);
    }

    /** BR-NEW-E: the event that withdrew the clip (newest first; there is only one, WITHDRAWN is final). */
    private Optional<com.stemotion.domain.project.entity.StatusHistory> latestWithdrawal(String projectId) {
        if (statusHistories == null) return Optional.empty();
        return statusHistories.findEventsWithActor(projectId, com.stemotion.domain.project.entity.StatusHistory.EventType.PIPELINE_TRANSITION)
            .stream()
            .filter(event -> event.getToStatus() == com.stemotion.domain.project.entity.ProjectStatus.WITHDRAWN)
            .findFirst();
    }

    @Transactional
    public PublishResponse publish(String projectId, PublishRequest request, String currentUserId) {
        ClipProject project = scriptService.lockOrThrow(projectId);

        scriptService.requireActive(project);

        boolean hasYoutubeTarget = request.targets().contains(PublishTarget.YOUTUBE);
        boolean hasInternalTarget = request.targets().contains(PublishTarget.INTERNAL_LIBRARY)
                || request.targets().contains(PublishTarget.LMS)
                || !hasYoutubeTarget;

        if (hasYoutubeTarget) {
            if (youtubeProperties == null || !youtubeProperties.isEnabled()) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "PUBLISH_TARGET_UNAVAILABLE", "YouTube OAuth publishing is not configured yet");
            }
            String workspaceId = project.getWorkspace().getId();
            var activeConn = youtubeConnectionRepository == null ? Optional.empty()
                    : youtubeConnectionRepository.findFirstByWorkspaceIdAndRevokedAtIsNullOrderByConnectedAtDesc(workspaceId);
            if (activeConn.isEmpty()) {
                throw new ApiException(HttpStatus.CONFLICT, "YOUTUBE_NOT_CONNECTED", "Workspace is not connected to a YouTube channel");
            }
        }

        // BR-NEW-E: WITHDRAWN is final; no publish and no YouTube retry.
        if (project.getVideoStatus() == VideoStatus.WITHDRAWN) {
            throw PublicationWithdrawalService.withdrawnProject(projectId);
        }

        if (stemArtifacts != null) {
            stemArtifacts.lock(project);
            var replay = stemArtifacts.publishReplay(project, currentUserId, request);
            if (replay != null) return replay;
        }

        if (hasInternalTarget && publicationRepository.existsByProjectIdAndPlatform(projectId, Publication.Platform.INTERNAL_LIBRARY)) {
            throw ApiException.conflict("This project already has an INTERNAL_LIBRARY publication");
        }

        Optional<Publication> existingYtPub = hasYoutubeTarget
                ? publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE)
                : Optional.empty();

        if (hasYoutubeTarget && existingYtPub.isPresent()) {
            Publication existing = existingYtPub.get();
            if (!"FAILED".equals(existing.getUploadStatus())) {
                throw ApiException.conflict("A publication for this project and platform already exists");
            }
        }

        boolean isRepublishingFailedYoutube = hasYoutubeTarget && existingYtPub.isPresent()
                && "FAILED".equals(existingYtPub.get().getUploadStatus());

        // A clip already published to the library may be sent to YouTube later, once, with YouTube as the only target.
        boolean isLateYoutube = hasYoutubeTarget && !hasInternalTarget && existingYtPub.isEmpty()
                && project.getVideoStatus() == VideoStatus.PUBLISHED
                && publicationRepository.existsByProjectIdAndPlatform(projectId, Publication.Platform.INTERNAL_LIBRARY);

        if (project.getVideoStatus() != VideoStatus.APPROVED && !isRepublishingFailedYoutube && !isLateYoutube) {
            throw ApiException.badRequest(
                "Clip is " + project.getVideoStatus() + "; only a QA-approved clip can be published"
            );
        }
        if (project.getVideoUrl() == null) {
            throw ApiException.badRequest("The project has no rendered video to publish");
        }
        Clip clip = clipArtifactService.requireCurrent(project, scriptService.currentVersion(project).getId());
        if (stem != null) stem.checkPublishFingerprint(project, scriptService.currentVersion(project), currentUserId);
        if (hasYoutubeTarget && youtubeUploadService != null) {
            // The upload runs after this call returns; a stopped render worker is reported now,
            // before anything is recorded, instead of as a failed upload a few seconds later.
            youtubeUploadService.unreadableVideo(clip.getVideoUrl()).ifPresent(problem -> {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "RENDERED_VIDEO_UNAVAILABLE",
                    "The rendered video cannot be read right now (" + problem
                        + "); the render worker may be offline. Nothing was published.");
            });
        }
        var artifactPublish = stemArtifacts == null ? null : stemArtifacts.beforePublish(project, clip, request);

        // Library exports must also produce a usable, safely escaped LMS iframe.
        if (request.targets().contains(PublishTarget.LMS) || hasInternalTarget) {
            VideoEmbed.build(clip.getVideoUrl());
        }

        // Automated QA is the last gate before a clip reaches students.
        QaReport qa = clipQaService.run(projectId);
        if (!qa.passed()) {
            throw ApiException.badRequest(
                "Kiểm tra tự động chưa đạt (%d lỗi). Xem GET /api/v1/scripts/%s/qa-report."
                    .formatted(qa.failCount(), projectId)
            );
        }

        String targets = request.targets().stream()
            .map(Enum::name)
            .collect(Collectors.joining(","));

        PublishRecord record = PublishRecord.builder()
            .project(project)
            .publishedBy(authService.findUserOrThrow(currentUserId))
            .targets(targets)
            .title(request.title())
            .description(request.description())
            .lmsEmbedCode(
                request.targets().contains(PublishTarget.LMS) ? VideoEmbed.build(clip.getVideoUrl()) : null
            )
            .build();

        record = publishRepository.save(record);
        String metadata;
        try {
            var data = new LinkedHashMap<String, Object>();
            data.put("legacyRecordId", record.getId());
            data.put("title", request.title());
            data.put("description", request.description());
            data.put("videoUrl", clip.getVideoUrl());
            data.put("lmsEmbedCode", record.getLmsEmbedCode());
            metadata = objectMapper.writeValueAsString(data);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize publication metadata", ex);
        }

        Publication publication = null;
        if (hasInternalTarget) {
            try {
                publication = publicationRepository.saveAndFlush(Publication.builder()
                    .project(project).clip(clip).publisher(record.getPublishedBy())
                    .platform(Publication.Platform.INTERNAL_LIBRARY)
                    .metadata(metadata).publishedAt(LocalDateTime.now()).build());
            } catch (DataIntegrityViolationException ex) {
                if (ex.getMostSpecificCause() instanceof SQLException cause && "23505".equals(cause.getSQLState())) {
                    throw ApiException.conflict("A publication for this project and platform already exists");
                }
                throw ex;
            }
        }

        Publication ytPublication = null;
        if (hasYoutubeTarget) {
            if (existingYtPub.isPresent()) {
                ytPublication = existingYtPub.get();
                ytPublication.setUploadStatus("PENDING");
                ytPublication.setUploadError(null);
                ytPublication.setClip(clip);
                ytPublication.setPublisher(record.getPublishedBy());
                ytPublication.setPublishedAt(LocalDateTime.now());
                ytPublication.setAttempts(ytPublication.getAttempts() + 1);
            } else {
                ytPublication = Publication.builder()
                    .project(project)
                    .clip(clip)
                    .publisher(record.getPublishedBy())
                    .platform(Publication.Platform.YOUTUBE)
                    .metadata(metadata)
                    .uploadStatus("PENDING")
                    .attempts(0)
                    .publishedAt(LocalDateTime.now())
                    .build();
            }
            ytPublication = publicationRepository.saveAndFlush(ytPublication);

            if (youtubeUploadService != null) {
                String pubId = ytPublication.getId();
                String projId = project.getId();
                String wsId = project.getWorkspace().getId();
                if (TransactionSynchronizationManager.isSynchronizationActive()) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override public void afterCommit() {
                            youtubeUploadService.uploadAsync(pubId, projId, wsId, request);
                        }
                    });
                } else {
                    youtubeUploadService.uploadAsync(pubId, projId, wsId, request);
                }
            }
        }

        Publication primaryPub = publication != null ? publication : ytPublication;
        if (stemArtifacts != null && primaryPub != null) {
            stemArtifacts.published(primaryPub, currentUserId, artifactPublish);
        }
        project.setVideoStatus(VideoStatus.PUBLISHED);
        projectRepository.save(project);
        if (notices != null) notices.announce(com.stemotion.domain.notification.NotificationMessages
            .published(projectId, currentUserId, project.getTitle()));

        if (contributions != null) contributions.record(projectId, currentUserId, com.stemotion.domain.collab.entity.CollabEnums.ContributionType.PUBLISHED, record.getId());
        var response = PublishResponse.from(record, ytPublication);
        if (stemArtifacts != null) stemArtifacts.rememberPublish(project, currentUserId, request, response);
        return response;
    }

}
