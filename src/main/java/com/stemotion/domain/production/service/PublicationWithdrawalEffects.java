package com.stemotion.domain.production.service;

import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.production.dto.ProductionDtos.VideoFileResult;
import com.stemotion.domain.production.dto.ProductionDtos.WithdrawalEffects;
import com.stemotion.domain.production.entity.Publication;
import com.stemotion.domain.production.repository.PublicationRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.youtube.service.YoutubeUploadService;
import com.stemotion.integration.client.RenderServiceClient;
import com.stemotion.integration.client.RenderServiceClient.QuarantineOutcome;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BR-NEW-E: the effects of a withdrawal outside the database. They run after the withdrawal
 * commits (never inside its transaction, so a slow worker or YouTube cannot hold the project lock),
 * and again on request, since each step is idempotent:
 *
 * <ul>
 *   <li>every rendered file of the clip that the render worker serves is quarantined there, so an
 *       LMS embed pasted elsewhere stops playing it; a file that another clip, not withdrawn, also
 *       uses is kept;</li>
 *   <li>every YouTube video still waiting for removal (WITHDRAW_MANUAL_REQUIRED) is set to private
 *       (WITHDRAWN); when the channel lacks the youtube.force-ssl scope it stays waiting, with a
 *       hint to connect the channel again.</li>
 * </ul>
 *
 * <p>Files on object storage (MinIO presigned URLs) are not reached; they expire on their own.
 */
@Service
@RequiredArgsConstructor
public class PublicationWithdrawalEffects {

    public static final String NOT_WITHDRAWN = "PROJECT_NOT_WITHDRAWN";

    /** A file the render worker serves: .../videos/<name>.mp4, the same names the worker accepts. */
    private static final Pattern WORKER_FILE = Pattern.compile(".*/videos/([A-Za-z0-9_-][A-Za-z0-9._-]{0,199}\\.mp4)");
    private static final Logger AUDIT = LoggerFactory.getLogger("stemotion.audit");

    private final ClipProjectRepository projectRepository;
    private final PublicationRepository publicationRepository;
    private final JdbcTemplate jdbc;
    private final RenderServiceClient renderClient;
    private final YoutubeUploadService youtube;

    /**
     * Deliberately outside any transaction (an outer one is suspended): it calls the worker and
     * YouTube, and every database write goes through its own short transaction.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public WithdrawalEffects apply(String projectId) {
        ClipProject project = projectRepository.findById(projectId)
            .orElseThrow(() -> ApiException.notFound("Project", projectId));
        if (project.getVideoStatus() != VideoStatus.WITHDRAWN) {
            throw new ApiException(HttpStatus.CONFLICT, NOT_WITHDRAWN,
                "Only a withdrawn clip has withdrawal effects to apply", Map.of("projectId", projectId));
        }

        List<VideoFileResult> files = quarantineFiles(projectId);
        boolean filesSettled = files.stream()
            .noneMatch(file -> "FAILED".equals(file.outcome()) || "NOT_CONFIGURED".equals(file.outcome()));

        for (Publication publication : publicationRepository.findByProjectId(projectId)) {
            if (publication.getPlatform() == Publication.Platform.YOUTUBE
                && PublicationWithdrawalService.YOUTUBE_MANUAL_REQUIRED.equals(publication.getUploadStatus())) {
                youtube.hideWithdrawnVideo(publication.getId());
            }
        }
        var publications = publicationRepository.findByProjectId(projectId).stream()
            .map(PublicationWithdrawalService::view)
            .toList();

        AUDIT.info("publication.withdrawal-effects project={} files={} filesSettled={} youtube={}",
            projectId, files.stream().map(file -> file.file() + ":" + file.outcome()).toList(), filesSettled,
            publications.stream().filter(p -> "YOUTUBE".equals(p.platform())).map(p -> p.uploadStatus()).toList());
        return new WithdrawalEffects(projectId, filesSettled, files, publications);
    }

    private List<VideoFileResult> quarantineFiles(String projectId) {
        Set<String> urls = new LinkedHashSet<>(jdbc.queryForList("""
            select video_url from clip_projects where id = ? and video_url is not null
            union select video_url from render_jobs where project_id = ? and video_url is not null
            union select c.video_url from clips c join render_jobs j on j.id = c.render_job_id where j.project_id = ?
            """, String.class, projectId, projectId, projectId));

        Set<String> seen = new LinkedHashSet<>();
        List<VideoFileResult> results = new ArrayList<>();
        for (String url : urls) {
            String file = workerFile(url);
            if (file == null) {
                String name = lastSegment(url);
                if (seen.add("external:" + name)) results.add(new VideoFileResult(name, "EXTERNAL"));
                continue;
            }
            if (!seen.add(file)) continue;
            if (usedElsewhere(projectId, file)) {
                results.add(new VideoFileResult(file, "SHARED"));
                continue;
            }
            QuarantineOutcome outcome = renderClient.quarantineVideo(file);
            results.add(new VideoFileResult(file, outcome.name()));
        }
        return results;
    }

    /** The worker file name behind a clip URL, or null when the URL is not a worker file. */
    public static String workerFile(String url) {
        if (url == null || url.isBlank()) return null;
        String path;
        try {
            path = URI.create(url.strip()).getPath();
        } catch (IllegalArgumentException ex) {
            return null;
        }
        if (path == null) return null;
        Matcher matcher = WORKER_FILE.matcher(path);
        return matcher.matches() ? matcher.group(1) : null;
    }

    private static String lastSegment(String url) {
        String withoutQuery = url.replaceFirst("[?#].*$", "");
        int slash = withoutQuery.lastIndexOf('/');
        return slash >= 0 ? withoutQuery.substring(slash + 1) : withoutQuery;
    }

    /** Another project that is not withdrawn points at the same worker file. */
    private boolean usedElsewhere(String projectId, String file) {
        String suffix = "%/videos/" + file.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        Integer count = jdbc.queryForObject("""
            select count(*) from (
                select id as project_id, video_url from clip_projects
                union all select project_id, video_url from render_jobs
                union all select j.project_id, c.video_url from clips c join render_jobs j on j.id = c.render_job_id
            ) u join clip_projects p on p.id = u.project_id
            where u.project_id <> ? and p.video_status <> 'WITHDRAWN'
              and (u.video_url like ? or u.video_url like ?)
            """, Integer.class, projectId, suffix, suffix + "?%");
        return count != null && count > 0;
    }
}
