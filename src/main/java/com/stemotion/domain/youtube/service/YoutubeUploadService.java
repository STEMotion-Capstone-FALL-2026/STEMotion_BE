package com.stemotion.domain.youtube.service;

import jakarta.annotation.PreDestroy;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stemotion.domain.production.dto.ProductionDtos.PublishRequest;
import com.stemotion.domain.production.entity.Clip;
import com.stemotion.domain.production.entity.Publication;
import com.stemotion.domain.production.entity.PublishRecord;
import com.stemotion.domain.production.repository.PublicationRepository;
import com.stemotion.domain.production.repository.PublishRecordRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.youtube.config.YoutubeProperties;
import com.stemotion.domain.youtube.entity.YoutubeChannelConnection;
import com.stemotion.domain.youtube.repository.YoutubeChannelConnectionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Slf4j
@Service
@RequiredArgsConstructor
public class YoutubeUploadService {

    private final YoutubeProperties properties;
    private final TokenEncryptionService encryptionService;
    private final YoutubeChannelConnectionRepository connectionRepository;
    private final PublicationRepository publicationRepository;
    private final PublishRecordRepository publishRecordRepository;
    private final ClipProjectRepository projectRepository;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    /** BR-NEW-E: the scope that lets the app change a video's privacy; youtube.upload cannot. */
    public static final String HIDE_SCOPE = "https://www.googleapis.com/auth/youtube.force-ssl";
    private static final String FULL_SCOPE = "https://www.googleapis.com/auth/youtube";
    /** Prefix of the upload error when the channel must be connected again to hide its video. */
    public static final String RECONNECT_REQUIRED = "RECONNECT_REQUIRED";

    /** Outcome of setting a withdrawn clip's YouTube video to private. */
    public enum HideOutcome { HIDDEN, GONE, RECONNECT_REQUIRED, FAILED }

    public record HideResult(HideOutcome outcome, String error) {
        static HideResult of(HideOutcome outcome) { return new HideResult(outcome, null); }
        public boolean settled() { return outcome == HideOutcome.HIDDEN || outcome == HideOutcome.GONE; }
    }

    private final ExecutorService uploadExecutor = Executors.newFixedThreadPool(4);

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    /** Live byte progress of the uploads running here; a bean when Spring builds this service. */
    @Autowired(required = false)
    private YoutubeUploadProgress progress = new YoutubeUploadProgress();

    /**
     * An upload that has not moved for this long no longer keeps its row alive: the longest single
     * wait is the 5 minute PUT to YouTube, so this is a little more than that.
     */
    static final Duration ALIVE_WINDOW = Duration.ofMinutes(6);

    public CompletableFuture<Void> uploadAsync(String publicationId, String projectId, String workspaceId, PublishRequest request) {
        YoutubeUploadProgress.Tracker tracker = progress.start(publicationId);
        return CompletableFuture.runAsync(() -> {
            try {
                executeUpload(publicationId, projectId, workspaceId, request, tracker);
            } catch (Exception e) {
                log.error("Unhandled error in YouTube upload for publication {}: {}", publicationId, e.getMessage());
                markFailed(publicationId, "Internal upload error: " + e.getMessage());
            } finally {
                progress.finish(publicationId, tracker);
            }
        }, uploadExecutor);
    }

    /** Live progress of a publication's upload on this server; empty when none is running here. */
    public Optional<YoutubeUploadProgress.Snapshot> progressOf(String publicationId) {
        return progress.snapshot(publicationId);
    }

    /**
     * Keeps the rows of the uploads running here fresh, so the stale-upload cleanup can tell a live
     * upload from one that died with a restart within about a minute.
     */
    @Scheduled(fixedDelayString = "${app.youtube.heartbeat-interval-ms:15000}", initialDelay = 15000)
    public int heartbeat() {
        List<String> alive = progress.aliveWithin(ALIVE_WINDOW);
        if (alive.isEmpty()) return 0;
        Integer touched = transactionTemplate.execute(s ->
            publicationRepository.touchActiveUploads(alive, LocalDateTime.now()));
        return touched == null ? 0 : touched;
    }

    private void executeUpload(String publicationId, String projectId, String workspaceId, PublishRequest request,
                               YoutubeUploadProgress.Tracker tracker) {
        // 1. Mark status UPLOADING and fetch clip videoUrl within transaction
        final String[] videoUrlHolder = new String[1];
        final boolean[] withdrawn = new boolean[1];
        transactionTemplate.executeWithoutResult(status -> {
            publicationRepository.lockById(publicationId).ifPresent(pub -> {
                if (pub.withdrawn()) {
                    // BR-NEW-E: withdrawn before the upload started; nothing reaches the channel.
                    pub.setUploadStatus(com.stemotion.domain.production.service.PublicationWithdrawalService.YOUTUBE_WITHDRAWN);
                    publicationRepository.save(pub);
                    withdrawn[0] = true;
                    return;
                }
                pub.setUploadStatus("UPLOADING");
                pub.setAttempts(pub.getAttempts() + 1);
                publicationRepository.save(pub);
                if (pub.getClip() != null) {
                    videoUrlHolder[0] = pub.getClip().getVideoUrl();
                }
            });
        });

        if (withdrawn[0]) {
            log.info("YouTube upload skipped for withdrawn publication {}", publicationId);
            return;
        }
        String videoUrl = videoUrlHolder[0];
        if (videoUrl == null || videoUrl.isBlank()) {
            markFailed(publicationId, "Clip has no video URL");
            return;
        }

        // 2. Fetch channel connection
        Optional<YoutubeChannelConnection> connOpt = connectionRepository
                .findFirstByWorkspaceIdAndRevokedAtIsNullOrderByConnectedAtDesc(workspaceId);
        if (connOpt.isEmpty()) {
            markFailed(publicationId, "Workspace is not connected to a YouTube channel");
            return;
        }

        YoutubeChannelConnection conn = connOpt.get();
        String rawRefreshToken;
        try {
            rawRefreshToken = encryptionService.decrypt(conn.getRefreshTokenCiphertext());
        } catch (Exception e) {
            markFailed(publicationId, "Failed to decrypt channel credentials");
            return;
        }

        // 3. Obtain access token
        String accessToken = refreshAccessToken(rawRefreshToken);
        if (accessToken == null) {
            markFailed(publicationId, "YouTube channel authorization revoked or expired (401)");
            return;
        }

        // 4. Load project info
        ClipProject project = projectRepository.findById(projectId).orElse(null);
        if (project == null) {
            markFailed(publicationId, "Project not found: " + projectId);
            return;
        }

        // 5. Construct metadata
        String metadataJson = buildMetadataJson(project, request);

        // Read the rendered video once, before YouTube is asked for an upload session: if it cannot
        // be read, nothing is sent to the channel and the publication fails with the reason.
        tracker.phase(YoutubeUploadProgress.Phase.FETCHING_VIDEO);
        VideoContent video = fetchVideoBytes(videoUrl, tracker);
        if (video.bytes() == null) {
            markFailed(publicationId, "Could not read the rendered video (" + video.problem()
                + "); nothing was sent to YouTube. Check the render worker, then publish again.");
            return;
        }
        byte[] videoBytes = video.bytes();

        // 6. Resumable Upload with retries
        int maxAttempts = 3;
        int currentAttempt = 0;
        String uploadLocation = null;
        String videoId = null;
        String fatalError = null;

        while (currentAttempt < maxAttempts && videoId == null && fatalError == null) {
            currentAttempt++;
            try {
                // Step A: Initiate upload session if not already obtained
                if (uploadLocation == null) {
                    tracker.phase(YoutubeUploadProgress.Phase.STARTING);
                    HttpRequest initReq = HttpRequest.newBuilder()
                            .uri(URI.create(properties.getUploadBaseUrl() + "?uploadType=resumable&part=snippet,status"))
                            .header("Authorization", "Bearer " + accessToken)
                            .header("Content-Type", "application/json; charset=UTF-8")
                            .header("X-Upload-Content-Type", "video/mp4")
                            .timeout(Duration.ofSeconds(20))
                            .POST(HttpRequest.BodyPublishers.ofString(metadataJson, StandardCharsets.UTF_8))
                            .build();

                    HttpResponse<String> initResp = httpClient.send(initReq, HttpResponse.BodyHandlers.ofString());
                    int status = initResp.statusCode();

                    if (status == 200 || status == 201) {
                        uploadLocation = initResp.headers().firstValue("Location")
                                .orElse(initResp.headers().firstValue("location").orElse(null));
                        if (uploadLocation == null) {
                            fatalError = "Missing Location header from YouTube resumable upload initiation";
                            break;
                        }
                    } else if (status == 403 || status == 400) {
                        String body = initResp.body();
                        if (body != null && (body.contains("quotaExceeded") || body.contains("uploadLimitExceeded"))) {
                            fatalError = "YouTube quota exceeded (quotaExceeded)";
                        } else if (status == 401 || (body != null && body.contains("invalid_grant"))) {
                            fatalError = "YouTube channel authorization revoked or expired (401)";
                        } else {
                            fatalError = "YouTube upload initiation rejected (" + status + "): " + extractErrorMessage(body);
                        }
                        break;
                    } else {
                        // 5xx or transient error
                        log.warn("Initiate upload attempt {} failed with status {}", currentAttempt, status);
                        if (currentAttempt < maxAttempts) {
                            sleepBackoff(currentAttempt);
                            continue;
                        } else {
                            fatalError = "Initiate upload failed after " + maxAttempts + " attempts with HTTP " + status;
                            break;
                        }
                    }
                }

                // Step B: Stream the video bytes read above to uploadLocation. Each byte the client
                // takes to send is counted, so the progress follows the transfer, not a guess.
                tracker.phase(YoutubeUploadProgress.Phase.SENDING, videoBytes.length);
                HttpRequest putReq = HttpRequest.newBuilder()
                        .uri(URI.create(uploadLocation))
                        .header("Content-Type", "video/mp4")
                        .timeout(Duration.ofMinutes(5))
                        .PUT(HttpRequest.BodyPublishers.fromPublisher(
                            HttpRequest.BodyPublishers.ofInputStream(
                                () -> tracker.counting(new java.io.ByteArrayInputStream(videoBytes))),
                            videoBytes.length))
                        .build();

                HttpResponse<String> putResp = httpClient.send(putReq, HttpResponse.BodyHandlers.ofString());
                int putStatus = putResp.statusCode();

                if (putStatus == 200 || putStatus == 201) {
                    JsonNode respJson = objectMapper.readTree(putResp.body());
                    videoId = respJson.path("id").asText(null);
                    if (videoId == null || videoId.isBlank()) {
                        fatalError = "YouTube upload succeeded but response missing video ID";
                    }
                } else if (putStatus == 403 || putStatus == 400) {
                    String body = putResp.body();
                    if (body != null && (body.contains("quotaExceeded") || body.contains("uploadLimitExceeded"))) {
                        fatalError = "YouTube quota exceeded (quotaExceeded)";
                    } else {
                        fatalError = "Video upload rejected (" + putStatus + "): " + extractErrorMessage(body);
                    }
                    break;
                } else {
                    log.warn("Upload transfer attempt {} failed with status {}", currentAttempt, putStatus);
                    if (currentAttempt < maxAttempts) {
                        sleepBackoff(currentAttempt);
                    } else {
                        fatalError = "Video upload failed after " + maxAttempts + " attempts with HTTP " + putStatus;
                    }
                }
            } catch (Exception e) {
                log.warn("Exception during upload attempt {}: {}", currentAttempt, e.getMessage());
                if (currentAttempt < maxAttempts) {
                    sleepBackoff(currentAttempt);
                } else {
                    fatalError = "Upload error after " + maxAttempts + " attempts: " + e.getMessage();
                }
            }
        }

        // 7. Update results in DB
        if (videoId != null) {
            String finalVideoId = videoId;
            String finalYoutubeUrl = "https://www.youtube.com/watch?v=" + videoId;
            final boolean[] withdrawnMeanwhile = new boolean[1];
            transactionTemplate.executeWithoutResult(s -> {
                publicationRepository.lockById(publicationId).ifPresent(pub -> {
                    pub.setExternalId(finalVideoId);
                    pub.setExternalUrl(finalYoutubeUrl);
                    // BR-NEW-E: withdrawn while uploading; the video now exists and is hidden below.
                    withdrawnMeanwhile[0] = pub.withdrawn();
                    pub.setUploadStatus(pub.withdrawn() ? com.stemotion.domain.production.service.PublicationWithdrawalService.YOUTUBE_MANUAL_REQUIRED : "UPLOADED");
                    pub.setUploadError(null);
                    publicationRepository.save(pub);
                });
                // Also update legacy PublishRecord if exists
                List<PublishRecord> records = publishRecordRepository.findByProjectIdOrderByCreatedAtDesc(projectId);
                for (PublishRecord r : records) {
                    if (r.getTargets() != null && r.getTargets().contains("YOUTUBE")) {
                        r.setYoutubeUrl(finalYoutubeUrl);
                        publishRecordRepository.save(r);
                    }
                }
            });
            log.info("YouTube upload completed successfully for publication {}: {}", publicationId, finalYoutubeUrl);
            if (withdrawnMeanwhile[0]) {
                HideResult hidden = canHide(conn.getScopes())
                    ? hideWithToken(accessToken, finalVideoId)
                    : reconnectRequired();
                settleWithdrawn(publicationId, hidden);
            }
        } else {
            markFailed(publicationId, fatalError != null ? fatalError : "Upload failed");
        }
    }

    private void markFailed(String publicationId, String error) {
        log.warn("Marking YouTube upload failed for publication {}: {}", publicationId, error);
        transactionTemplate.executeWithoutResult(status -> {
            publicationRepository.lockById(publicationId).ifPresent(pub -> {
                pub.setUploadStatus(pub.withdrawn() ? com.stemotion.domain.production.service.PublicationWithdrawalService.YOUTUBE_WITHDRAWN : "FAILED");
                pub.setUploadError(error);
                publicationRepository.save(pub);
            });
        });
    }

    /**
     * BR-NEW-E: sets the YouTube video of a withdrawn publication to private, then records the
     * outcome: WITHDRAWN once hidden (or gone from the channel), otherwise it stays
     * WITHDRAW_MANUAL_REQUIRED with the reason in uploadError. Returns null when the publication has
     * nothing left to hide. Safe to call again.
     */
    public HideResult hideWithdrawnVideo(String publicationId) {
        record Target(String workspaceId, String videoId) {}
        Target target = transactionTemplate.execute(s -> publicationRepository.findById(publicationId)
            .filter(pub -> pub.withdrawn() && pub.getPlatform() == Publication.Platform.YOUTUBE
                && com.stemotion.domain.production.service.PublicationWithdrawalService.YOUTUBE_MANUAL_REQUIRED.equals(pub.getUploadStatus()))
            .map(pub -> new Target(pub.getProject().getWorkspace().getId(), pub.getExternalId()))
            .orElse(null));
        if (target == null) return null;
        HideResult result = target.videoId() == null || target.videoId().isBlank()
            ? new HideResult(HideOutcome.FAILED, "The upload was interrupted, so the video id is unknown; check the channel and remove it by hand")
            : hideVideo(target.workspaceId(), target.videoId());
        settleWithdrawn(publicationId, result);
        return result;
    }

    /** Sets the video to private with the workspace's channel connection. */
    HideResult hideVideo(String workspaceId, String videoId) {
        if (!properties.isEnabled()) {
            return new HideResult(HideOutcome.FAILED, "YouTube publishing is not configured");
        }
        Optional<YoutubeChannelConnection> connection = connectionRepository
                .findFirstByWorkspaceIdAndRevokedAtIsNullOrderByConnectedAtDesc(workspaceId);
        if (connection.isEmpty() || !canHide(connection.get().getScopes())) {
            return reconnectRequired();
        }
        String accessToken;
        try {
            accessToken = refreshAccessToken(encryptionService.decrypt(connection.get().getRefreshTokenCiphertext()));
        } catch (Exception e) {
            accessToken = null;
        }
        if (accessToken == null) {
            return new HideResult(HideOutcome.RECONNECT_REQUIRED,
                RECONNECT_REQUIRED + ": the channel authorization was revoked or expired; connect the channel again");
        }
        return hideWithToken(accessToken, videoId);
    }

    /** A connection grants the hide scope when it carries youtube.force-ssl or the full youtube scope. */
    public static boolean canHide(String grantedScopes) {
        if (grantedScopes == null) return false;
        for (String scope : grantedScopes.trim().split("\\s+")) {
            if (HIDE_SCOPE.equals(scope) || FULL_SCOPE.equals(scope)) return true;
        }
        return false;
    }

    private static HideResult reconnectRequired() {
        return new HideResult(HideOutcome.RECONNECT_REQUIRED,
            RECONNECT_REQUIRED + ": the channel was connected without permission to change a video's privacy; connect it again");
    }

    /**
     * videos.update with part=status resets every mutable status field it is not given, so the
     * current status is read first and sent back with privacyStatus=private. publishAt is left out
     * on purpose: a scheduled video must not go public later.
     */
    HideResult hideWithToken(String accessToken, String videoId) {
        String videosUrl = properties.getApiBaseUrl() + "/youtube/v3/videos";
        try {
            HttpResponse<String> current = httpClient.send(HttpRequest.newBuilder()
                    .uri(URI.create(videosUrl + "?part=status&id=" + urlEncode(videoId)))
                    .header("Authorization", "Bearer " + accessToken)
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofString());
            HideResult refused = refusal(current);
            if (refused != null) return refused;
            JsonNode items = objectMapper.readTree(current.body()).path("items");
            if (!items.isArray() || items.isEmpty()) {
                return HideResult.of(HideOutcome.GONE);
            }
            JsonNode status = items.get(0).path("status");
            if ("private".equals(status.path("privacyStatus").asText()) && !status.hasNonNull("publishAt")) {
                return HideResult.of(HideOutcome.HIDDEN);
            }
            Map<String, Object> newStatus = new LinkedHashMap<>();
            newStatus.put("privacyStatus", "private");
            for (String field : List.of("embeddable", "license", "publicStatsViewable",
                    "selfDeclaredMadeForKids", "containsSyntheticMedia")) {
                if (status.has(field) && !status.get(field).isNull()) {
                    newStatus.put(field, objectMapper.treeToValue(status.get(field), Object.class));
                }
            }
            String body = objectMapper.writeValueAsString(Map.of("id", videoId, "status", newStatus));
            HttpResponse<String> updated = httpClient.send(HttpRequest.newBuilder()
                    .uri(URI.create(videosUrl + "?part=status"))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .timeout(Duration.ofSeconds(15))
                    .PUT(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build(), HttpResponse.BodyHandlers.ofString());
            refused = refusal(updated);
            return refused != null ? refused : HideResult.of(HideOutcome.HIDDEN);
        } catch (Exception e) {
            log.warn("Hiding YouTube video {} failed: {}", videoId, e.getMessage());
            return new HideResult(HideOutcome.FAILED, "Could not reach YouTube: " + e.getMessage());
        }
    }

    /** Null for a 2xx answer; otherwise what the refusal means for the withdrawal. */
    private HideResult refusal(HttpResponse<String> response) {
        int status = response.statusCode();
        if (status >= 200 && status < 300) return null;
        String body = response.body();
        if (status == 404) return HideResult.of(HideOutcome.GONE);
        if (status == 401 || (status == 403 && body != null
                && (body.contains("insufficientPermissions") || body.contains("ACCESS_TOKEN_SCOPE_INSUFFICIENT")))) {
            return new HideResult(HideOutcome.RECONNECT_REQUIRED,
                RECONNECT_REQUIRED + ": YouTube refused the change (" + status + "): " + extractErrorMessage(body));
        }
        return new HideResult(HideOutcome.FAILED, "YouTube refused the change (" + status + "): " + extractErrorMessage(body));
    }

    /** Records a hide attempt on a withdrawn publication that still waits for it. */
    private void settleWithdrawn(String publicationId, HideResult result) {
        transactionTemplate.executeWithoutResult(s -> publicationRepository.lockById(publicationId).ifPresent(pub -> {
            if (!pub.withdrawn() || !com.stemotion.domain.production.service.PublicationWithdrawalService.YOUTUBE_MANUAL_REQUIRED.equals(pub.getUploadStatus())) {
                return;
            }
            if (result.settled()) {
                pub.setUploadStatus(com.stemotion.domain.production.service.PublicationWithdrawalService.YOUTUBE_WITHDRAWN);
                pub.setUploadError(null);
            } else {
                pub.setUploadError(result.error());
            }
            publicationRepository.save(pub);
        }));
        log.info("Withdrawn publication {}: YouTube video {}", publicationId, result.outcome());
    }

    private String refreshAccessToken(String rawRefreshToken) {
        String requestBody = "client_id=" + urlEncode(properties.getClientId())
                + "&client_secret=" + urlEncode(properties.getClientSecret())
                + "&refresh_token=" + urlEncode(rawRefreshToken)
                + "&grant_type=refresh_token";

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(properties.getTokenUrl()))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .timeout(Duration.ofSeconds(15))
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                JsonNode json = objectMapper.readTree(response.body());
                if (json.hasNonNull("access_token")) {
                    return json.get("access_token").asText();
                }
            } else {
                log.warn("Refresh token exchange returned status {}", response.statusCode());
            }
        } catch (Exception e) {
            log.error("Failed to refresh token: {}", e.getMessage());
        }
        return null;
    }

    private String buildMetadataJson(ClipProject project, PublishRequest request) {
        String title = request.title();
        if (title == null || title.isBlank()) {
            title = project.getTitle();
        }
        if (title != null && title.length() > 100) {
            title = title.substring(0, 100);
        }

        StringBuilder desc = new StringBuilder();
        if (request.description() != null && !request.description().isBlank()) {
            desc.append(request.description()).append("\n\n");
        }
        if (project.getSubject() != null) {
            desc.append("Môn học: ").append(project.getSubject().name()).append("\n");
        }
        if (project.getGradeLevel() != null) {
            desc.append("Khối lớp: ").append(project.getGradeLevel()).append("\n");
        }
        desc.append("\nNội dung minh hoạ, cần giáo viên kiểm tra");

        List<String> tags = request.tags();
        if (tags == null || tags.isEmpty()) {
            tags = new ArrayList<>();
            tags.add("STEM");
            tags.add("STEMotion");
            if (project.getSubject() != null) {
                tags.add(project.getSubject().name());
            }
        }

        String privacy = request.privacyStatus();
        if (privacy == null || privacy.isBlank()) {
            privacy = "private";
        }

        boolean madeForKids = Boolean.TRUE.equals(request.selfDeclaredMadeForKids());

        Map<String, Object> snippet = new LinkedHashMap<>();
        snippet.put("title", title);
        snippet.put("description", desc.toString());
        snippet.put("tags", tags);
        snippet.put("categoryId", "27"); // Education
        snippet.put("defaultLanguage", "vi");

        Map<String, Object> status = new LinkedHashMap<>();
        status.put("privacyStatus", privacy);
        status.put("selfDeclaredMadeForKids", madeForKids);

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("snippet", snippet);
        root.put("status", status);

        try {
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize YouTube video metadata", e);
        }
    }

    /** The rendered video's bytes, or null with the reason they could not be read. */
    record VideoContent(byte[] bytes, String problem) {
        static VideoContent of(byte[] bytes) {
            return bytes == null || bytes.length == 0 ? missing("the video is empty") : new VideoContent(bytes, null);
        }

        static VideoContent missing(String problem) {
            return new VideoContent(null, problem);
        }
    }

    /**
     * Reads the rendered MP4. Never invents content: an unreachable worker, a missing file or an
     * empty body is reported, so the upload fails instead of putting a broken video on the channel.
     */
    VideoContent fetchVideoBytes(String videoUrl) {
        return fetchVideoBytes(videoUrl, new YoutubeUploadProgress().start("fetch"));
    }

    /** As above, counting the bytes read into the tracker against the size the worker announces. */
    VideoContent fetchVideoBytes(String videoUrl, YoutubeUploadProgress.Tracker tracker) {
        try {
            if (videoUrl.startsWith("http://") || videoUrl.startsWith("https://")) {
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(videoUrl))
                        .timeout(Duration.ofSeconds(30))
                        .GET()
                        .build();
                HttpResponse<InputStream> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream body = resp.body()) {
                    if (resp.statusCode() != 200) {
                        return VideoContent.missing("HTTP " + resp.statusCode());
                    }
                    long size = resp.headers().firstValueAsLong("Content-Length").orElse(-1L);
                    tracker.phase(YoutubeUploadProgress.Phase.FETCHING_VIDEO, size);
                    return VideoContent.of(tracker.counting(body).readAllBytes());
                }
            }
            File file = new File(videoUrl.replaceFirst("^file:", ""));
            if (!file.isFile()) {
                return VideoContent.missing("file not found");
            }
            tracker.phase(YoutubeUploadProgress.Phase.FETCHING_VIDEO, file.length());
            try (InputStream in = tracker.counting(new FileInputStream(file))) {
                return VideoContent.of(in.readAllBytes());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return VideoContent.missing("interrupted");
        } catch (Exception e) {
            log.warn("Error reading video content from {}: {}", videoUrl, e.getMessage());
            return VideoContent.missing(e.getClass().getSimpleName());
        }
    }

    /**
     * Checks, before a publication is queued, that the rendered MP4 can be read now: asks the worker
     * for its first byte only. Returns why it cannot be read (worker stopped, tunnel answering 502,
     * file gone), or empty when it can.
     */
    public Optional<String> unreadableVideo(String videoUrl) {
        if (videoUrl == null || videoUrl.isBlank()) return Optional.of("no video URL");
        if (!videoUrl.startsWith("http://") && !videoUrl.startsWith("https://")) {
            return new File(videoUrl.replaceFirst("^file:", "")).isFile() ? Optional.empty() : Optional.of("file not found");
        }
        try {
            HttpResponse<Void> resp = httpClient.send(HttpRequest.newBuilder()
                    .uri(URI.create(videoUrl))
                    .header("Range", "bytes=0-0")
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build(), HttpResponse.BodyHandlers.discarding());
            int status = resp.statusCode();
            return status >= 200 && status < 300 ? Optional.empty() : Optional.of("HTTP " + status);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.of("interrupted");
        } catch (Exception e) {
            log.warn("Rendered video {} cannot be reached: {}", videoUrl, e.getMessage());
            return Optional.of("render worker unreachable");
        }
    }

    private String extractErrorMessage(String body) {
        if (body == null || body.isBlank()) return "Unknown error";
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode err = root.path("error");
            if (err.hasNonNull("message")) {
                return err.get("message").asText();
            }
        } catch (Exception ignored) {}
        return body.length() > 200 ? body.substring(0, 200) : body;
    }

    private void sleepBackoff(int attempt) {
        try {
            Thread.sleep(attempt * 500L);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private String urlEncode(String value) {
        return value == null ? "" : URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    @PreDestroy
    public void shutdown() {
        log.info("Shutting down YouTube upload executor...");
        uploadExecutor.shutdown();
        try {
            if (!uploadExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                uploadExecutor.shutdownNow();
                if (!uploadExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                    log.warn("YouTube upload executor did not terminate cleanly");
                }
            }
        } catch (InterruptedException e) {
            uploadExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public int cleanupStaleUploads(LocalDateTime cutoff) {
        List<Publication> stale = publicationRepository.findStaleUploads(Publication.Platform.YOUTUBE, cutoff);
        if (stale.isEmpty()) {
            return 0;
        }
        log.info("Found {} stale YouTube uploads to clean up (cutoff: {})", stale.size(), cutoff);
        int cleaned = 0;
        for (Publication pub : stale) {
            try {
                transactionTemplate.executeWithoutResult(status -> {
                    Publication p = publicationRepository.lockById(pub.getId()).orElse(null);
                    if (p != null && ("PENDING".equals(p.getUploadStatus()) || "UPLOADING".equals(p.getUploadStatus()))) {
                        // BR-NEW-E: an interrupted upload of a withdrawn clip may have reached the channel
                        // (UPLOADING); one that never started (PENDING) did not.
                        p.setUploadStatus(!p.withdrawn() ? "FAILED"
                            : "UPLOADING".equals(p.getUploadStatus())
                                ? com.stemotion.domain.production.service.PublicationWithdrawalService.YOUTUBE_MANUAL_REQUIRED
                                : com.stemotion.domain.production.service.PublicationWithdrawalService.YOUTUBE_WITHDRAWN);
                        p.setUploadError("interrupted, please republish");
                        publicationRepository.save(p);
                    }
                });
                cleaned++;
            } catch (Exception e) {
                log.error("Failed to clean up stale publication {}: {}", pub.getId(), e.getMessage());
            }
        }
        return cleaned;
    }

    /**
     * Fails uploads whose row has gone without a heartbeat for staleUploadTimeoutMinutes: their
     * thread died, usually with a restart of the server. A live upload refreshes its row every
     * 15 seconds (heartbeat), so it is never caught here.
     */
    @Scheduled(fixedDelayString = "${app.youtube.cleanup-interval-ms:30000}", initialDelay = 10000)
    public int cleanupStaleUploads() {
        if (!properties.isEnabled()) {
            return 0;
        }
        int timeoutMinutes = properties.getStaleUploadTimeoutMinutes();
        if (timeoutMinutes <= 0) {
            timeoutMinutes = 2;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(timeoutMinutes);
        return cleanupStaleUploads(cutoff);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        cleanupStaleUploads();
    }

}
