package com.stemotion.domain.production.service;

import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.service.AuthService;
import com.stemotion.domain.collab.entity.CollabEnums.ContributionType;
import com.stemotion.domain.collab.service.ContributionService;
import com.stemotion.domain.production.dto.ProductionDtos.WithdrawRequest;
import com.stemotion.domain.production.dto.ProductionDtos.WithdrawResponse;
import com.stemotion.domain.production.dto.ProductionDtos.WithdrawnPublication;
import com.stemotion.domain.production.entity.Publication;
import com.stemotion.domain.production.repository.PublicationRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.entity.ProjectStatus;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.project.service.StatusHistoryService;
import com.stemotion.domain.script.service.ScriptService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * BR-NEW-E: takes a published clip out of circulation. WITHDRAWN is final: the clip is not
 * rendered, approved or published again; fixing it means archiving the project and starting a new
 * one.
 *
 * <p>In one transaction, under the project lock (P1 order: project, then its publications):
 * the project moves to WITHDRAWN, every publication row records who withdrew it, when and why
 * (rows are kept), the history gets a PIPELINE_TRANSITION PUBLISHED -> WITHDRAWN with the reason,
 * and a PUBLICATION_WITHDRAWN contribution is recorded.
 *
 * <p>Effects: the internal library drops the clip at once, and the API stops handing out embed
 * codes for it. An uploaded YouTube video is marked WITHDRAW_MANUAL_REQUIRED here; once this
 * transaction commits, {@link PublicationWithdrawalEffects} sets it to private (WITHDRAWN) and asks
 * the render worker to stop serving the clip's files, so an LMS embed pasted elsewhere stops
 * playing. An upload still in flight is hidden by the upload worker when it finishes.
 *
 * <p>Allowed even when the workspace is INACTIVE or ARCHIVED (BR-NEW-D), and when the project
 * itself is archived: it only reduces exposure, so nobody has to reopen a project to take its clip
 * down. The project stays archived; the history records the clip's own PUBLISHED -> WITHDRAWN.
 */
@Service
@RequiredArgsConstructor
public class PublicationWithdrawalService {

    public static final String REASON_REQUIRED = "WITHDRAW_REASON_REQUIRED";
    public static final String WITHDRAWN = "PROJECT_WITHDRAWN";
    public static final String NOT_PUBLISHED = "PROJECT_NOT_PUBLISHED";

    /** YouTube publication states after a withdrawal. */
    public static final String YOUTUBE_MANUAL_REQUIRED = "WITHDRAW_MANUAL_REQUIRED";
    public static final String YOUTUBE_WITHDRAWN = "WITHDRAWN";

    static final int MAX_REASON = 2000;
    private static final Logger AUDIT = LoggerFactory.getLogger("stemotion.audit");

    private final ScriptService scriptService;
    private final ClipProjectRepository projectRepository;
    private final PublicationRepository publicationRepository;
    private final StatusHistoryService statusHistoryService;
    private final AuthService authService;

    @Autowired(required = false)
    private ContributionService contributions;

    /** 409 for any write that a WITHDRAWN clip refuses (render, publish, retry). */
    public static ApiException withdrawnProject(String projectId) {
        return new ApiException(HttpStatus.CONFLICT, WITHDRAWN,
            "The clip was withdrawn; archive this project and start a new one to publish again",
            Map.of("projectId", projectId));
    }

    @Transactional
    public WithdrawResponse withdraw(String projectId, WithdrawRequest request, String actorId) {
        String reason = request == null || request.reason() == null ? "" : request.reason().strip();
        if (reason.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, REASON_REQUIRED, "A reason is required to withdraw a publication");
        }
        if (reason.length() > MAX_REASON) {
            throw new ApiException(HttpStatus.BAD_REQUEST, REASON_REQUIRED,
                "The reason is limited to %d characters".formatted(MAX_REASON));
        }

        ClipProject project = scriptService.lockIgnoringWorkspaceStatus(projectId);
        if (project.getVideoStatus() == VideoStatus.WITHDRAWN) {
            throw withdrawnProject(projectId);
        }
        if (project.getVideoStatus() != VideoStatus.PUBLISHED) {
            throw new ApiException(HttpStatus.CONFLICT, NOT_PUBLISHED,
                "Clip is " + project.getVideoStatus() + "; only a published clip can be withdrawn",
                Map.of("projectId", projectId, "videoStatus", String.valueOf(project.getVideoStatus())));
        }

        User actor = authService.findUserOrThrow(actorId);
        LocalDateTime now = LocalDateTime.now();
        List<Publication> publications = publicationRepository.lockByProjectId(projectId);
        for (Publication publication : publications) {
            publication.setWithdrawnAt(now);
            publication.setWithdrawnBy(actorId);
            publication.setWithdrawReason(reason);
            if (publication.getPlatform() == Publication.Platform.YOUTUBE) {
                publication.setUploadStatus(youtubeStateAfterWithdrawal(publication.getUploadStatus()));
            }
        }
        publicationRepository.saveAll(publications);

        boolean archived = Boolean.TRUE.equals(project.getArchived());
        // An archived project reports ARCHIVED as its pipeline status; the clip itself was PUBLISHED.
        ProjectStatus from = archived ? ProjectStatus.PUBLISHED : project.getPipelineStatus();
        project.setVideoStatus(VideoStatus.WITHDRAWN);
        projectRepository.save(project);
        statusHistoryService.recordWithdrawal(project, from, actor, reason);
        if (contributions != null) {
            contributions.record(projectId, actorId, ContributionType.PUBLICATION_WITHDRAWN, projectId);
        }
        AUDIT.info("publication.withdrawn project={} actor={} publications={} reason={}",
            projectId, actorId, publications.size(), reason.replaceAll("[\\r\\n]+", " "));

        return new WithdrawResponse(projectId, VideoStatus.WITHDRAWN, now, reason,
            publications.stream().map(PublicationWithdrawalService::view).toList());
    }

    /**
     * UPLOADED: the video is on the channel, so it must be removed by hand. PENDING/UPLOADING: the
     * worker settles it when it finishes (see YoutubeUploadService). FAILED or none: nothing is on
     * the channel.
     */
    static String youtubeStateAfterWithdrawal(String uploadStatus) {
        if (uploadStatus == null) return YOUTUBE_WITHDRAWN;
        return switch (uploadStatus) {
            case "UPLOADED", YOUTUBE_MANUAL_REQUIRED -> YOUTUBE_MANUAL_REQUIRED;
            case "PENDING", "UPLOADING" -> uploadStatus;
            default -> YOUTUBE_WITHDRAWN;
        };
    }

    static WithdrawnPublication view(Publication publication) {
        boolean youtube = publication.getPlatform() == Publication.Platform.YOUTUBE;
        String status = publication.getUploadStatus();
        boolean manual = youtube && (YOUTUBE_MANUAL_REQUIRED.equals(status) || "PENDING".equals(status) || "UPLOADING".equals(status));
        String error = youtube ? publication.getUploadError() : null;
        boolean reconnect = manual && error != null
            && error.startsWith(com.stemotion.domain.youtube.service.YoutubeUploadService.RECONNECT_REQUIRED);
        return new WithdrawnPublication(publication.getPlatform().name(), status, publication.getExternalUrl(), manual,
            error, reconnect);
    }
}
