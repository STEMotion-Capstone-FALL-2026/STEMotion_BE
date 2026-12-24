package com.stemotion.domain.youtube;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stemotion.core.enums.StemEnums.*;
import com.stemotion.core.exception.ApiException;
import com.stemotion.core.security.WorkspaceAccess;
import com.stemotion.domain.auth.entity.SystemRole;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.repository.UserRepository;
import com.stemotion.domain.auth.service.AuthService;
import com.stemotion.domain.production.dto.ProductionDtos.PublishRequest;
import com.stemotion.domain.production.dto.ProductionDtos.PublishResponse;
import com.stemotion.domain.production.entity.Clip;
import com.stemotion.domain.production.entity.Publication;
import com.stemotion.domain.production.entity.RenderJob;
import com.stemotion.domain.production.repository.ClipRepository;
import com.stemotion.domain.production.repository.PublicationRepository;
import com.stemotion.domain.production.repository.PublishRecordRepository;
import com.stemotion.domain.production.repository.RenderJobRepository;
import com.stemotion.domain.production.service.ClipArtifactService;
import com.stemotion.domain.production.service.PublicationWithdrawalService;
import com.stemotion.domain.production.service.PublishService;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.review.dto.QaDtos.QaReport;
import com.stemotion.domain.review.service.ClipQaService;
import com.stemotion.domain.script.entity.ScriptVersion;
import com.stemotion.domain.script.repository.SceneRepository;
import com.stemotion.domain.script.repository.ScriptVersionRepository;
import com.stemotion.domain.script.service.ScriptService;
import com.stemotion.domain.stem.StemRepository;
import com.stemotion.domain.stem.StemService;
import com.stemotion.domain.stem.StemValidator;
import com.stemotion.domain.workspace.entity.Workspace;
import com.stemotion.domain.workspace.entity.WorkspaceMember;
import com.stemotion.domain.workspace.entity.WorkspaceRole;
import com.stemotion.domain.workspace.repository.WorkspaceMemberRepository;
import com.stemotion.domain.workspace.repository.WorkspaceRepository;
import com.stemotion.domain.youtube.config.YoutubeProperties;
import com.stemotion.domain.youtube.dto.YoutubeDtos.ConnectResponse;
import com.stemotion.domain.youtube.dto.YoutubeDtos.ConnectionStatusResponse;
import com.stemotion.domain.youtube.entity.YoutubeChannelConnection;
import com.stemotion.domain.youtube.repository.YoutubeChannelConnectionRepository;
import com.stemotion.domain.youtube.service.TokenEncryptionService;
import com.stemotion.domain.youtube.service.YoutubeOAuthService;
import com.stemotion.domain.youtube.service.YoutubeStateService;
import com.stemotion.domain.youtube.service.YoutubeUploadService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@DataJpaTest(properties = {
    "app.stem.enabled=true",
    "spring.flyway.enabled=true",
    "spring.jpa.hibernate.ddl-auto=validate",
    "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect"
})
@ActiveProfiles("stem-p3-test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
    PublishService.class,
    YoutubeOAuthService.class,
    YoutubeUploadService.class,
    YoutubeStateService.class,
    TokenEncryptionService.class,
    YoutubeProperties.class,
    ClipArtifactService.class,
    WorkspaceAccess.class,
    StemRepository.class,
    StemValidator.class,
    StemService.class, com.stemotion.domain.curriculum.CurriculumCatalog.class
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class YoutubePublishAcceptanceTest {

    static EmbeddedPostgres pg;
    static HttpServer fakeGoogleServer;
    static int fakeServerPort;

    static AtomicInteger tokenAttempts = new AtomicInteger(0);
    static AtomicInteger initUploadAttempts = new AtomicInteger(0);
    static AtomicInteger putVideoAttempts = new AtomicInteger(0);
    static volatile String lastInitiatedMetadata = "";
    static volatile boolean simulateQuotaExceeded = false;
    static volatile boolean simulateRevokedToken = false;
    static volatile boolean simulate5xxThenSuccess = false;
    // BR-NEW-E: the scope the fake consent grants, a gate that holds the video transfer, and what
    // the app sent to videos.update.
    static final String UPLOAD_SCOPE = "https://www.googleapis.com/auth/youtube.upload";
    static volatile String grantedScope = UPLOAD_SCOPE;
    static volatile java.util.concurrent.CountDownLatch holdTransfer;
    static volatile String lastStatusUpdate = "";
    static AtomicInteger statusUpdates = new AtomicInteger(0);
    // The rendered MP4 the worker serves, and the bytes the app sent to YouTube.
    static final String RENDERED_MP4 = "RENDERED-MP4-BYTES";
    static volatile String lastUploadedBody = "";

    @TestConfiguration
    static class Config {
        @Bean
        DataSource dataSource() throws Exception {
            pg = EmbeddedPostgres.builder().start();
            return pg.getDatabase("postgres", "postgres", Map.of("stringtype", "unspecified"));
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    @BeforeAll
    static void startFakeGoogleServer() throws Exception {
        fakeGoogleServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fakeServerPort = fakeGoogleServer.getAddress().getPort();

        // 1. Token Endpoint
        fakeGoogleServer.createContext("/token", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                tokenAttempts.incrementAndGet();
                byte[] reqBytes = exchange.getRequestBody().readAllBytes();
                String body = new String(reqBytes, StandardCharsets.UTF_8);

                if (simulateRevokedToken) {
                    sendJson(exchange, 401, "{\"error\":\"invalid_grant\",\"error_description\":\"Token has been expired or revoked.\"}");
                    return;
                }

                if (body.contains("grant_type=authorization_code")) {
                    sendJson(exchange, 200, "{\"access_token\":\"mock-access-token-123\",\"refresh_token\":\"mock-refresh-token-xyz\",\"expires_in\":3600,\"scope\":\"" + grantedScope + "\"}");
                } else if (body.contains("grant_type=refresh_token")) {
                    sendJson(exchange, 200, "{\"access_token\":\"mock-refreshed-access-token-456\",\"expires_in\":3600}");
                } else {
                    sendJson(exchange, 400, "{\"error\":\"unsupported_grant_type\"}");
                }
            }
        });

        // 2. Channel Endpoint
        fakeGoogleServer.createContext("/youtube/v3/channels", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                sendJson(exchange, 200, "{\"items\":[{\"id\":\"UC_TEST_CHANNEL_123\",\"snippet\":{\"title\":\"STEMotion Educational Channel\"}}]}");
            }
        });

        // 3. Resumable Upload Initiation
        fakeGoogleServer.createContext("/upload/youtube/v3/videos", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                initUploadAttempts.incrementAndGet();
                byte[] reqBytes = exchange.getRequestBody().readAllBytes();
                lastInitiatedMetadata = new String(reqBytes, StandardCharsets.UTF_8);

                if (simulateQuotaExceeded) {
                    sendJson(exchange, 403, "{\"error\":{\"errors\":[{\"reason\":\"quotaExceeded\"}],\"message\":\"The request cannot be completed because you have exceeded your quota.\",\"code\":403}}");
                    return;
                }

                if (simulate5xxThenSuccess && initUploadAttempts.get() == 1) {
                    sendJson(exchange, 503, "{\"error\":\"Service Temporarily Unavailable\"}");
                    return;
                }

                exchange.getResponseHeaders().set("Location", "http://127.0.0.1:" + fakeServerPort + "/upload-session/session_id_999");
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            }
        });

        // 4. Video Transfer Endpoint
        fakeGoogleServer.createContext("/upload-session/session_id_999", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                putVideoAttempts.incrementAndGet();
                lastUploadedBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                var gate = holdTransfer;
                if (gate != null) {
                    try {
                        gate.await(20, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                if (simulate5xxThenSuccess && putVideoAttempts.get() == 1) {
                    sendJson(exchange, 500, "{\"error\":\"Internal Server Error during upload\"}");
                    return;
                }

                sendJson(exchange, 200, "{\"id\":\"yt_vid_test_xyz789\",\"snippet\":{\"title\":\"STEM Video\"}}");
            }
        });

        // 4b. videos.list / videos.update (part=status): a public video, scheduled, embeddable
        fakeGoogleServer.createContext("/youtube/v3/videos", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if ("PUT".equals(exchange.getRequestMethod())) {
                    statusUpdates.incrementAndGet();
                    lastStatusUpdate = body;
                    sendJson(exchange, 200, "{\"id\":\"yt_vid_test_xyz789\"}");
                    return;
                }
                sendJson(exchange, 200, "{\"items\":[{\"id\":\"yt_vid_test_xyz789\",\"status\":{\"uploadStatus\":\"processed\","
                    + "\"privacyStatus\":\"public\",\"publishAt\":\"2027-01-01T00:00:00Z\",\"license\":\"youtube\","
                    + "\"embeddable\":true,\"publicStatsViewable\":true,\"madeForKids\":false,\"selfDeclaredMadeForKids\":false}}]}");
            }
        });

        // 5. Revoke Endpoint
        // 5. The render worker: serves the rendered MP4; any other file is missing.
        fakeGoogleServer.createContext("/videos/", exchange -> {
            if (exchange.getRequestURI().getPath().endsWith("/video.mp4")) {
                byte[] bytes = RENDERED_MP4.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "video/mp4");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            } else {
                sendJson(exchange, 404, "{\"error\":\"Video not found\"}");
            }
        });

        fakeGoogleServer.createContext("/revoke", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            }
        });

        // Several handlers at once: with the default single thread one slow exchange held up every
        // later request (the upload worker's next call waited ~25 s), which made the test flaky.
        fakeGoogleServer.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        fakeGoogleServer.start();
    }

    /**
     * Waits for the upload worker to bring a publication to the given status: up to 30 s, polling
     * every 100 ms, returning as soon as it gets there (the assertions that follow say what went wrong).
     */
    static void awaitUploadStatus(java.util.function.Supplier<java.util.Optional<Publication>> lookup, String status)
            throws InterruptedException {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        while (System.nanoTime() < deadline) {
            if (lookup.get().map(Publication::getUploadStatus).filter(status::equals).isPresent()) return;
            Thread.sleep(100);
        }
    }

    @AfterAll
    static void tearDownAll() throws Exception {
        if (fakeGoogleServer != null) {
            fakeGoogleServer.stop(0);
            if (fakeGoogleServer.getExecutor() instanceof java.util.concurrent.ExecutorService pool) pool.shutdownNow();
        }
        if (pg != null) pg.close();
    }

    @MockBean AuthService authService;
    @MockBean ClipQaService clipQaService;
    @MockBean ScriptService scriptService;

    @Autowired PublishService publishService;
    @Autowired YoutubeOAuthService oauthService;
    @Autowired YoutubeUploadService uploadService;
    @Autowired YoutubeProperties youtubeProperties;
    @Autowired YoutubeChannelConnectionRepository connectionRepository;
    @Autowired PublicationRepository publicationRepository;
    @Autowired PublishRecordRepository publishRecordRepository;
    @Autowired TokenEncryptionService encryptionService;
    @Autowired YoutubeStateService stateService;
    @Autowired ClipArtifactService clipArtifactService;
    @Autowired StemService stemService;
    @Autowired JdbcTemplate jdbc;

    @Autowired UserRepository users;
    @Autowired WorkspaceRepository workspaces;
    @Autowired WorkspaceMemberRepository members;
    @Autowired ClipProjectRepository projects;
    @Autowired ScriptVersionRepository versions;
    @Autowired SceneRepository scenes;
    @Autowired RenderJobRepository renderJobs;
    @Autowired ClipRepository clips;
    @Autowired PlatformTransactionManager manager;

    TransactionTemplate tx;
    String adminId, writerId, producerId, workspaceId, projectId, versionId, clipId;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(manager);

        // Reset server simulation flags
        tokenAttempts.set(0);
        initUploadAttempts.set(0);
        putVideoAttempts.set(0);
        lastInitiatedMetadata = "";
        simulateQuotaExceeded = false;
        simulateRevokedToken = false;
        simulate5xxThenSuccess = false;
        grantedScope = UPLOAD_SCOPE;
        holdTransfer = null;
        lastStatusUpdate = "";
        statusUpdates.set(0);
        lastUploadedBody = "";

        // Configure properties to point to fake server
        youtubeProperties.setEnabled(true);
        youtubeProperties.setClientId("test-client-id");
        youtubeProperties.setClientSecret("test-client-secret");
        youtubeProperties.setTokenKey("0123456789abcdef0123456789abcdef");
        youtubeProperties.setRedirectUri("http://localhost:8080/api/v1/youtube/oauth/callback");
        youtubeProperties.setReturnUrl("http://localhost:3000/workspaces/%s/settings");
        youtubeProperties.setAuthUrl("http://127.0.0.1:" + fakeServerPort + "/auth");
        youtubeProperties.setTokenUrl("http://127.0.0.1:" + fakeServerPort + "/token");
        youtubeProperties.setRevokeUrl("http://127.0.0.1:" + fakeServerPort + "/revoke");
        youtubeProperties.setApiBaseUrl("http://127.0.0.1:" + fakeServerPort);
        youtubeProperties.setUploadBaseUrl("http://127.0.0.1:" + fakeServerPort + "/upload/youtube/v3/videos");

        // Set up Mockito answers
        when(authService.findUserOrThrow(anyString())).thenAnswer(inv -> users.findById(inv.getArgument(0)).orElseThrow());
        when(clipQaService.run(anyString())).thenAnswer(inv -> new QaReport(inv.getArgument(0), true, 0, 0, List.of()));
        when(scriptService.getOrThrow(anyString())).thenAnswer(inv -> projects.findById(inv.getArgument(0)).orElseThrow());
        when(scriptService.lockOrThrow(anyString())).thenAnswer(inv -> projects.findById(inv.getArgument(0)).orElseThrow());
        when(scriptService.currentVersion(any())).thenAnswer(inv -> versions.findById(versionId).orElseThrow());

        tx.executeWithoutResult(status -> {
            publicationRepository.deleteAll();
            publishRecordRepository.deleteAll();
            connectionRepository.deleteAll();

            User admin = users.saveAndFlush(User.builder()
                .username("yt-admin-" + UUID.randomUUID().toString().substring(0, 10))
                .fullName("Test Admin")
                .email("admin-" + UUID.randomUUID() + "@example.com")
                .systemRole(SystemRole.ADMIN)
                .authVersion(1L)
                .build());
            adminId = admin.getId();

            User writer = users.saveAndFlush(User.builder()
                .username("yt-writer-" + UUID.randomUUID().toString().substring(0, 10))
                .fullName("Test Writer")
                .email("writer-" + UUID.randomUUID() + "@example.com")
                .systemRole(SystemRole.USER)
                .authVersion(1L)
                .build());
            writerId = writer.getId();

            User producer = users.saveAndFlush(User.builder()
                .username("yt-producer-" + UUID.randomUUID().toString().substring(0, 10))
                .fullName("Test Producer")
                .email("producer-" + UUID.randomUUID() + "@example.com")
                .systemRole(SystemRole.USER)
                .authVersion(1L)
                .build());
            producerId = producer.getId();

            Workspace ws = workspaces.saveAndFlush(Workspace.builder()
                .name("YT Workspace " + UUID.randomUUID())
                .createdBy(admin)
                .build());
            workspaceId = ws.getId();

            members.saveAndFlush(WorkspaceMember.builder().workspace(ws).user(writer).role(WorkspaceRole.WRITER).build());
            members.saveAndFlush(WorkspaceMember.builder().workspace(ws).user(producer).role(WorkspaceRole.PRODUCER).build());

            ClipProject cp = projects.saveAndFlush(ClipProject.builder()
                .title("STEM Lesson: Newton Laws")
                .subject(StemSubject.Physics)
                .gradeLevel("GRADE_10")
                .owner(writer)
                .workspace(ws)
                .videoStatus(VideoStatus.APPROVED)
                .videoUrl("http://127.0.0.1:" + fakeServerPort + "/videos/video.mp4")
                .build());
            projectId = cp.getId();

            ScriptVersion sv = versions.saveAndFlush(ScriptVersion.builder()
                .project(cp)
                .createdBy(writer)
                .versionNo(1)
                .title("Test Version")
                .isCurrent(true)
                .build());
            versionId = sv.getId();

            RenderJob job = renderJobs.saveAndFlush(RenderJob.builder()
                .project(cp)
                .scriptVersion(sv)
                .requestedBy(producer)
                .status(RenderStatus.COMPLETED)
                .progress(100)
                .videoUrl(cp.getVideoUrl())
                .resolution(RenderResolution.RES_1080P)
                .fps(30)
                .build());

            Clip c = clips.saveAndFlush(Clip.builder()
                .renderJob(job)
                .videoUrl(cp.getVideoUrl())
                .build());
            clipId = c.getId();
        });
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private void connectWorkspaceToYoutube() {
        ConnectResponse connectResp = oauthService.buildAuthorizationUrl(workspaceId, producerId);
        String authUrl = connectResp.authorizationUrl();
        String state = authUrl.substring(authUrl.indexOf("state=") + 6);
        oauthService.handleCallback("good-code-123", state);
    }

    @Test
    void RF08_DISABLED_KEEPS_REJECTION() {
        youtubeProperties.setEnabled(false);

        PublishRequest request = new PublishRequest(
            List.of(PublishTarget.YOUTUBE),
            "Video Title",
            "Video Description"
        );

        assertThatThrownBy(() -> publishService.publish(projectId, request, producerId))
            .isInstanceOfSatisfying(ApiException.class, ex -> {
                assertThat(ex.getCode()).isEqualTo("PUBLISH_TARGET_UNAVAILABLE");
                assertThat(ex.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            });
    }

    @Test
    void RF08_CONNECT_STATE_SIGNED() {
        // 1. Invalid state (tampered) fails
        assertThatThrownBy(() -> oauthService.handleCallback("good-code", "invalid-state-token"))
            .isInstanceOfSatisfying(ApiException.class, ex -> {
                assertThat(ex.getCode()).isEqualTo("INVALID_STATE");
            });

        // 2. Valid state succeeds and encrypts token in database
        ConnectResponse connectResp = oauthService.buildAuthorizationUrl(workspaceId, producerId);
        String authUrl = connectResp.authorizationUrl();
        String state = authUrl.substring(authUrl.indexOf("state=") + 6);

        String redirectUrl = oauthService.handleCallback("code-xyz", state);
        assertThat(redirectUrl).contains(workspaceId);

        // Verify DB
        Optional<YoutubeChannelConnection> connOpt = connectionRepository
            .findFirstByWorkspaceIdAndRevokedAtIsNullOrderByConnectedAtDesc(workspaceId);
        assertThat(connOpt).isPresent();
        YoutubeChannelConnection conn = connOpt.get();

        assertThat(conn.getChannelId()).isEqualTo("UC_TEST_CHANNEL_123");
        assertThat(conn.getChannelTitle()).isEqualTo("STEMotion Educational Channel");
        // Verify ciphertext is NOT plaintext
        assertThat(conn.getRefreshTokenCiphertext()).doesNotContain("mock-refresh-token-xyz");
        // Verify it decrypts cleanly to original token
        assertThat(encryptionService.decrypt(conn.getRefreshTokenCiphertext())).isEqualTo("mock-refresh-token-xyz");
    }

    @Test
    void RF08_STATUS_NEVER_RETURNS_TOKEN() {
        connectWorkspaceToYoutube();

        ConnectionStatusResponse status = oauthService.getConnectionStatus(workspaceId);
        assertThat(status.connected()).isTrue();
        assertThat(status.channelId()).isEqualTo("UC_TEST_CHANNEL_123");
        assertThat(status.channelTitle()).isEqualTo("STEMotion Educational Channel");
        assertThat(status.connectedBy()).isEqualTo(producerId);

        // Verify DTO does not have token fields and toString does not reveal secrets
        String json = status.toString();
        assertThat(json).doesNotContain("mock-refresh-token");
        assertThat(json).doesNotContain("mock-access-token");
    }

    @Test
    void RF08_PUBLISH_NOT_CONNECTED_409() {
        // Workspace not connected yet
        PublishRequest request = new PublishRequest(
            List.of(PublishTarget.YOUTUBE),
            "Newton Laws",
            "Physics lesson"
        );

        assertThatThrownBy(() -> publishService.publish(projectId, request, producerId))
            .isInstanceOfSatisfying(ApiException.class, ex -> {
                assertThat(ex.getCode()).isEqualTo("YOUTUBE_NOT_CONNECTED");
                assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
            });
    }

    /** Publishes to YouTube, holds the transfer, withdraws the clip meanwhile, then lets the upload finish. */
    private Publication publishAndWithdrawDuringTheUpload() throws Exception {
        holdTransfer = new java.util.concurrent.CountDownLatch(1);
        publishService.publish(projectId, new PublishRequest(List.of(PublishTarget.YOUTUBE), "Newton Laws Lesson",
            "Comprehensive physics guide", null, null, null, List.of("Physics"), "public", false), producerId);
        awaitUploadStatus(() -> publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE), "UPLOADING");
        // What PublicationWithdrawalService commits on the row; the worker only reads withdrawn_at.
        jdbc.update("update publications set withdrawn_at = current_timestamp, withdrawn_by = ?, withdraw_reason = 'Sai' "
            + "where project_id = ?", producerId, projectId);
        holdTransfer.countDown();
        for (int i = 0; i < 300; i++) {
            Publication pub = publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE).orElseThrow();
            if (PublicationWithdrawalService.YOUTUBE_WITHDRAWN.equals(pub.getUploadStatus()) || pub.getUploadError() != null) return pub;
            Thread.sleep(100);
        }
        return publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE).orElseThrow();
    }

    @Test
    void BR_NEW_E_UPLOAD_FINISHED_AFTER_WITHDRAWAL_IS_SET_PRIVATE() throws Exception {
        grantedScope = UPLOAD_SCOPE + " https://www.googleapis.com/auth/youtube.readonly " + YoutubeUploadService.HIDE_SCOPE;
        connectWorkspaceToYoutube();

        Publication pub = publishAndWithdrawDuringTheUpload();

        assertThat(pub.getUploadStatus()).isEqualTo(PublicationWithdrawalService.YOUTUBE_WITHDRAWN);
        assertThat(pub.getUploadError()).isNull();
        assertThat(pub.getExternalId()).isEqualTo("yt_vid_test_xyz789");
        assertThat(statusUpdates.get()).isEqualTo(1);
        // The current status goes back with privacy set to private; the schedule is dropped.
        assertThat(lastStatusUpdate).contains("\"id\":\"yt_vid_test_xyz789\"", "\"privacyStatus\":\"private\"",
            "\"embeddable\":true", "\"license\":\"youtube\"", "\"publicStatsViewable\":true", "\"selfDeclaredMadeForKids\":false");
        assertThat(lastStatusUpdate).doesNotContain("publishAt", "\"public\"", "uploadStatus", "\"madeForKids\"");
        // A second attempt finds nothing left to hide.
        assertThat(uploadService.hideWithdrawnVideo(pub.getId())).isNull();
        assertThat(statusUpdates.get()).isEqualTo(1);
    }

    @Test
    void BR_NEW_E_WITHOUT_THE_HIDE_SCOPE_THE_VIDEO_WAITS_FOR_A_RECONNECT() throws Exception {
        connectWorkspaceToYoutube(); // consent granted youtube.upload only

        Publication pub = publishAndWithdrawDuringTheUpload();

        assertThat(pub.getUploadStatus()).isEqualTo(PublicationWithdrawalService.YOUTUBE_MANUAL_REQUIRED);
        assertThat(pub.getUploadError()).startsWith(YoutubeUploadService.RECONNECT_REQUIRED);
        assertThat(statusUpdates.get()).isZero();
        assertThat(oauthService.getConnectionStatus(workspaceId).canHideVideos()).isFalse();

        // After the channel is connected again with the scope, retrying the effects hides the video.
        grantedScope = UPLOAD_SCOPE + " " + YoutubeUploadService.HIDE_SCOPE;
        connectWorkspaceToYoutube();
        assertThat(oauthService.getConnectionStatus(workspaceId).canHideVideos()).isTrue();
        YoutubeUploadService.HideResult retried = uploadService.hideWithdrawnVideo(pub.getId());

        assertThat(retried.outcome()).isEqualTo(YoutubeUploadService.HideOutcome.HIDDEN);
        Publication after = publicationRepository.findById(pub.getId()).orElseThrow();
        assertThat(after.getUploadStatus()).isEqualTo(PublicationWithdrawalService.YOUTUBE_WITHDRAWN);
        assertThat(after.getUploadError()).isNull();
        assertThat(lastStatusUpdate).contains("\"privacyStatus\":\"private\"");
    }

    @Test
    void BR_NEW_E_THE_CONSENT_ASKS_FOR_THE_HIDE_SCOPE() {
        String url = oauthService.buildAuthorizationUrl(workspaceId, producerId).authorizationUrl();
        assertThat(java.net.URLDecoder.decode(url, StandardCharsets.UTF_8)).contains(YoutubeUploadService.HIDE_SCOPE);
        assertThat(YoutubeUploadService.canHide(UPLOAD_SCOPE)).isFalse();
        assertThat(YoutubeUploadService.canHide(UPLOAD_SCOPE + " " + YoutubeUploadService.HIDE_SCOPE)).isTrue();
        assertThat(YoutubeUploadService.canHide("https://www.googleapis.com/auth/youtube")).isTrue();
        assertThat(YoutubeUploadService.canHide(null)).isFalse();
    }

    @Test
    void RF08_UPLOAD_HAPPY_PATH() throws Exception {
        connectWorkspaceToYoutube();

        PublishRequest request = new PublishRequest(
            List.of(PublishTarget.YOUTUBE),
            "Newton Laws Lesson",
            "Comprehensive physics guide",
            null, null, null,
            List.of("Physics", "Science", "Grade10"),
            "private",
            false
        );

        PublishResponse response = publishService.publish(projectId, request, producerId);

        assertThat(response.projectId()).isEqualTo(projectId);
        assertThat(response.uploadStatus()).isEqualTo("PENDING");

        // Wait for the async upload worker to finish
        awaitUploadStatus(() -> publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE), "UPLOADED");

        Publication finalPub = publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE).orElseThrow();
        assertThat(finalPub.getUploadStatus()).isEqualTo("UPLOADED");
        assertThat(finalPub.getExternalId()).isEqualTo("yt_vid_test_xyz789");
        assertThat(finalPub.getExternalUrl()).isEqualTo("https://www.youtube.com/watch?v=yt_vid_test_xyz789");
        // The rendered MP4 itself reached YouTube
        assertThat(lastUploadedBody).isEqualTo(RENDERED_MP4);

        // Verify metadata sent to Google
        assertThat(lastInitiatedMetadata).contains("\"title\":\"Newton Laws Lesson\"");
        assertThat(lastInitiatedMetadata).contains("\"categoryId\":\"27\"");
        assertThat(lastInitiatedMetadata).contains("\"privacyStatus\":\"private\"");
        assertThat(lastInitiatedMetadata).contains("Nội dung minh hoạ, cần giáo viên kiểm tra");

        // Verify GET publications
        List<PublishResponse> history = publishService.findByProject(projectId);
        assertThat(history).isNotEmpty();
        PublishResponse first = history.get(0);
        assertThat(first.uploadStatus()).isEqualTo("UPLOADED");
        assertThat(first.externalId()).isEqualTo("yt_vid_test_xyz789");
    }

    @Test
    void UPLOAD_PROGRESS_IS_REPORTED_AND_KEEPS_THE_UPLOAD_ALIVE() throws Exception {
        connectWorkspaceToYoutube();
        holdTransfer = new java.util.concurrent.CountDownLatch(1);
        publishService.publish(projectId, new PublishRequest(List.of(PublishTarget.YOUTUBE), "Progress", null,
            null, null, null, List.of(), "private", false), producerId);

        // The fake reads every byte, then holds its answer: the whole MP4 has been sent.
        long deadline = System.currentTimeMillis() + 15_000;
        com.stemotion.domain.production.dto.ProductionDtos.UploadProgress progress = null;
        while (System.currentTimeMillis() < deadline) {
            progress = publishService.findByProject(projectId).get(0).uploadProgress();
            if (progress != null && "PROCESSING".equals(progress.phase())) break;
            Thread.sleep(50);
        }
        int size = RENDERED_MP4.getBytes(StandardCharsets.UTF_8).length;
        assertThat(progress).isNotNull();
        assertThat(progress.phase()).isEqualTo("PROCESSING");
        assertThat(progress.bytesDone()).isEqualTo(size);
        assertThat(progress.bytesTotal()).isEqualTo((long) size);
        assertThat(progress.percent()).isEqualTo(100);

        // A live upload whose row was last written long ago is kept alive by the heartbeat.
        Publication running = publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE).orElseThrow();
        jdbc.update("update publications set updated_at = now() - interval '10 minutes' where id = ?", running.getId());
        assertThat(uploadService.heartbeat()).isEqualTo(1);
        uploadService.cleanupStaleUploads();
        assertThat(publicationRepository.findById(running.getId()).orElseThrow().getUploadStatus()).isEqualTo("UPLOADING");

        holdTransfer.countDown();
        awaitUploadStatus(() -> publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE), "UPLOADED");
        assertThat(publishService.findByProject(projectId).get(0).uploadProgress()).isNull();
        assertThat(uploadService.heartbeat()).isZero();
    }

    @Test
    void AN_UPLOAD_WITHOUT_A_HEARTBEAT_FOR_TWO_MINUTES_IS_FAILED() {
        connectWorkspaceToYoutube();
        Clip clip = clips.findById(clipId).orElseThrow();
        ClipProject project = projects.findById(projectId).orElseThrow();
        User producer = users.findById(producerId).orElseThrow();
        Publication pub = publicationRepository.saveAndFlush(Publication.builder()
            .project(project).clip(clip).publisher(producer)
            .platform(Publication.Platform.YOUTUBE).uploadStatus("UPLOADING")
            .publishedAt(java.time.LocalDateTime.now().minusMinutes(5)).attempts(1).build());

        // Written 30 s ago: may still be running on another instance that is shutting down.
        jdbc.update("update publications set updated_at = now() - interval '30 seconds' where id = ?", pub.getId());
        uploadService.cleanupStaleUploads();
        assertThat(publicationRepository.findById(pub.getId()).orElseThrow().getUploadStatus()).isEqualTo("UPLOADING");

        // No heartbeat for 3 minutes: the upload died with a restart; it can be sent again at once.
        jdbc.update("update publications set updated_at = now() - interval '3 minutes' where id = ?", pub.getId());
        uploadService.cleanupStaleUploads();
        Publication failed = publicationRepository.findById(pub.getId()).orElseThrow();
        assertThat(failed.getUploadStatus()).isEqualTo("FAILED");
        assertThat(failed.getUploadError()).isEqualTo("interrupted, please republish");
    }

    @Test
    void RF08_UNREADABLE_VIDEO_FAILS_WITHOUT_UPLOADING() throws Exception {
        connectWorkspaceToYoutube();
        // The worker no longer has the file (404), as after a disk loss or a quarantine.
        String missing = "http://127.0.0.1:" + fakeServerPort + "/videos/missing.mp4";
        jdbc.update("update clip_projects set video_url = ? where id = ?", missing, projectId);
        jdbc.update("update render_jobs set video_url = ? where project_id = ?", missing, projectId);
        jdbc.update("update clips set video_url = ? where id = ?", missing, clipId);

        // Refused at once: the publisher learns it now, the clip stays APPROVED and nothing is queued.
        assertThatThrownBy(() -> publishService.publish(projectId, new PublishRequest(
            List.of(PublishTarget.YOUTUBE), "Missing Video", "The worker lost the file"), producerId))
            .isInstanceOfSatisfying(ApiException.class, ex -> {
                assertThat(ex.getCode()).isEqualTo("RENDERED_VIDEO_UNAVAILABLE");
                assertThat(ex.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                assertThat(ex.getMessage()).contains("HTTP 404");
            });

        assertThat(publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE)).isEmpty();
        assertThat(projects.findById(projectId).orElseThrow().getVideoStatus()).isEqualTo(VideoStatus.APPROVED);
        // Nothing reached the channel: no upload session, no transfer, no placeholder bytes.
        assertThat(initUploadAttempts.get()).isZero();
        assertThat(putVideoAttempts.get()).isZero();
        assertThat(lastUploadedBody).isEmpty();
    }

    @Test
    void PUBLISH_REFUSED_WHILE_THE_RENDER_WORKER_IS_DOWN() throws Exception {
        connectWorkspaceToYoutube();
        // The worker is not running: nothing listens on the port, as after a reboot without Docker.
        int closedPort;
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        String offline = "http://127.0.0.1:" + closedPort + "/videos/video.mp4";
        jdbc.update("update clip_projects set video_url = ? where id = ?", offline, projectId);
        jdbc.update("update render_jobs set video_url = ? where project_id = ?", offline, projectId);
        jdbc.update("update clips set video_url = ? where id = ?", offline, clipId);

        assertThatThrownBy(() -> publishService.publish(projectId, new PublishRequest(
            List.of(PublishTarget.YOUTUBE), "Worker Down", "The render worker is off"), producerId))
            .isInstanceOfSatisfying(ApiException.class, ex -> {
                assertThat(ex.getCode()).isEqualTo("RENDERED_VIDEO_UNAVAILABLE");
                assertThat(ex.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            });

        assertThat(publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE)).isEmpty();
        assertThat(initUploadAttempts.get()).isZero();
    }

    @Test
    void RF08_RETRY_5XX_THEN_SUCCESS() throws Exception {
        connectWorkspaceToYoutube();
        simulate5xxThenSuccess = true;

        PublishRequest request = new PublishRequest(
            List.of(PublishTarget.YOUTUBE),
            "Transient 5xx Test",
            "Testing retry"
        );

        publishService.publish(projectId, request, producerId);

        awaitUploadStatus(() -> publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE), "UPLOADED");

        Publication finalPub = publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE).orElseThrow();
        assertThat(finalPub.getUploadStatus()).isEqualTo("UPLOADED");
        assertThat(finalPub.getExternalId()).isEqualTo("yt_vid_test_xyz789");
        // Check that retry happened
        assertThat(initUploadAttempts.get()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void RF08_QUOTA_NO_RETRY() throws Exception {
        connectWorkspaceToYoutube();
        simulateQuotaExceeded = true;

        PublishRequest request = new PublishRequest(
            List.of(PublishTarget.YOUTUBE),
            "Quota Test",
            "Testing quota error"
        );

        publishService.publish(projectId, request, producerId);

        awaitUploadStatus(() -> publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE), "FAILED");

        Publication finalPub = publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE).orElseThrow();
        assertThat(finalPub.getUploadStatus()).isEqualTo("FAILED");
        assertThat(finalPub.getUploadError()).contains("quotaExceeded");
        // No retry for quota exceeded!
        assertThat(initUploadAttempts.get()).isEqualTo(1);
    }

    @Test
    void RF08_REVOKED_401_FAILED() throws Exception {
        connectWorkspaceToYoutube();
        simulateRevokedToken = true;

        PublishRequest request = new PublishRequest(
            List.of(PublishTarget.YOUTUBE),
            "Revoked Token Test",
            "Testing 401"
        );

        publishService.publish(projectId, request, producerId);

        awaitUploadStatus(() -> publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE), "FAILED");

        Publication finalPub = publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE).orElseThrow();
        assertThat(finalPub.getUploadStatus()).isEqualTo("FAILED");
        assertThat(finalPub.getUploadError()).contains("401");
        // Did not initiate upload since token was revoked
        assertThat(initUploadAttempts.get()).isEqualTo(0);
    }

    @Test
    void RF08_STEM_FINGERPRINT_GATE_STILL_APPLIES() {
        connectWorkspaceToYoutube();

        // Configure workspace in STRICT mode
        jdbc.update("insert into stem_settings(workspace_id,revision,mode,policy_ids,default_policy_id,legacy_modes) values(?,?,?,?,?,'[]'::jsonb) on conflict(workspace_id) do update set mode=excluded.mode",
                workspaceId, 1, "STRICT", "[\"00000000-0000-0000-0000-000000000001\"]", null);

        // Insert brief on version so STEM fingerprint check triggers
        jdbc.update("insert into stem_briefs(id, version_id, revision, status, readiness, payload) values(?, ?, 1, 'DRAFT', 'INCOMPLETE', '{}'::jsonb)", UUID.randomUUID().toString(), versionId);

        PublishRequest request = new PublishRequest(
            List.of(PublishTarget.YOUTUBE),
            "Gate Test",
            "Testing STEM gate before publication"
        );

        // When script has not been approved with matching STEM fingerprint in STRICT mode, publish is blocked
        assertThatThrownBy(() -> publishService.publish(projectId, request, producerId))
            .isInstanceOfSatisfying(ApiException.class, ex -> {
                assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
            });

        // Ensure no publication was created
        assertThat(publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE)).isEmpty();
    }

    @Test
    void RF08_REPUBLISH_AFTER_FAILED_REUSES_ROW() throws Exception {
        connectWorkspaceToYoutube();
        simulateQuotaExceeded = true;

        PublishRequest request1 = new PublishRequest(
            List.of(PublishTarget.YOUTUBE),
            "Failed First Try",
            "Will fail due to quota"
        );

        publishService.publish(projectId, request1, producerId);

        awaitUploadStatus(() -> publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE), "FAILED");

        Publication failedPub = publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE).orElseThrow();
        String initialPubId = failedPub.getId();
        assertThat(failedPub.getUploadStatus()).isEqualTo("FAILED");

        // Now fix the quota and republish
        simulateQuotaExceeded = false;
        PublishRequest request2 = new PublishRequest(
            List.of(PublishTarget.YOUTUBE),
            "Retry After Failure",
            "Should succeed and reuse row"
        );

        PublishResponse resp2 = publishService.publish(projectId, request2, producerId);
        assertThat(resp2.uploadStatus()).isEqualTo("PENDING");

        awaitUploadStatus(() -> publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE), "UPLOADED");

        Publication recoveredPub = publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE).orElseThrow();
        // Verifies that the row was reused!
        assertThat(recoveredPub.getId()).isEqualTo(initialPubId);
        assertThat(recoveredPub.getUploadStatus()).isEqualTo("UPLOADED");
        assertThat(recoveredPub.getExternalId()).isEqualTo("yt_vid_test_xyz789");
    }

    @Test
    void LIBRARY_PUBLISHED_CLIP_CAN_BE_SENT_TO_YOUTUBE_LATER_ONCE() throws Exception {
        connectWorkspaceToYoutube();
        // Published to the library only (the fixture's HTTP video URL cannot make an LMS embed, so the state is set here).
        jdbc.update("insert into publications(id, clip_id, publisher_id, platform, project_id, published_at) "
            + "values (?::uuid, ?::uuid, ?, 'INTERNAL_LIBRARY', ?, now())", UUID.randomUUID().toString(), clipId, producerId, projectId);
        jdbc.update("update clip_projects set video_status = 'PUBLISHED' where id = ?", projectId);
        assertThat(publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE)).isEmpty();

        // The library target cannot come back with it: the library publication already exists.
        assertThatThrownBy(() -> publishService.publish(projectId, new PublishRequest(
            List.of(PublishTarget.INTERNAL_LIBRARY, PublishTarget.YOUTUBE), "Both Again", null), producerId))
            .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT));

        PublishResponse late = publishService.publish(projectId, new PublishRequest(
            List.of(PublishTarget.YOUTUBE), "Sent Later", "After the library"), producerId);
        assertThat(late.uploadStatus()).isEqualTo("PENDING");
        awaitUploadStatus(() -> publicationRepository.findByProjectIdAndPlatform(projectId, Publication.Platform.YOUTUBE), "UPLOADED");
        assertThat(lastInitiatedMetadata).contains("\"title\":\"Sent Later\"");
        assertThat(jdbc.queryForObject("select video_status from clip_projects where id = ?", String.class, projectId))
            .isEqualTo("PUBLISHED");
        assertThat(jdbc.queryForObject("select count(*) from publications where project_id = ? and platform = 'INTERNAL_LIBRARY'",
            Integer.class, projectId)).isEqualTo(1);

        // Once on YouTube, a second send is refused.
        assertThatThrownBy(() -> publishService.publish(projectId, new PublishRequest(
            List.of(PublishTarget.YOUTUBE), "Twice", null), producerId))
            .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(initUploadAttempts.get()).isEqualTo(1);
    }

    @Test
    void RF08_STALE_UPLOAD_MARKED_FAILED() {
        connectWorkspaceToYoutube();

        Clip clip = clips.findById(clipId).orElseThrow();
        ClipProject project = projects.findById(projectId).orElseThrow();
        User producer = users.findById(producerId).orElseThrow();

        Publication pub = publicationRepository.saveAndFlush(Publication.builder()
            .project(project)
            .clip(clip)
            .publisher(producer)
            .platform(Publication.Platform.YOUTUBE)
            .uploadStatus("UPLOADING")
            .publishedAt(java.time.LocalDateTime.now().minusMinutes(40))
            .attempts(1)
            .build());

        // Backdate updated_at via JDBC to simulate 35 minutes of inactivity
        jdbc.update("update publications set updated_at = now() - interval '35 minutes' where id = ?", pub.getId());

        int cleaned = uploadService.cleanupStaleUploads();
        assertThat(cleaned).isGreaterThanOrEqualTo(1);

        Publication cleanedPub = publicationRepository.findById(pub.getId()).orElseThrow();
        assertThat(cleanedPub.getUploadStatus()).isEqualTo("FAILED");
        assertThat(cleanedPub.getUploadError()).isEqualTo("interrupted, please republish");
    }

    @Test
    void RF08_REPUBLISH_AFTER_INTERRUPTED() throws Exception {
        connectWorkspaceToYoutube();

        Clip clip = clips.findById(clipId).orElseThrow();
        ClipProject project = projects.findById(projectId).orElseThrow();
        User producer = users.findById(producerId).orElseThrow();

        Publication pub = publicationRepository.saveAndFlush(Publication.builder()
            .project(project)
            .clip(clip)
            .publisher(producer)
            .platform(Publication.Platform.YOUTUBE)
            .uploadStatus("PENDING")
            .publishedAt(java.time.LocalDateTime.now().minusMinutes(50))
            .attempts(1)
            .build());

        // Backdate updated_at
        jdbc.update("update publications set updated_at = now() - interval '45 minutes' where id = ?", pub.getId());

        // Clean up stale upload
        uploadService.cleanupStaleUploads();
        Publication failedPub = publicationRepository.findById(pub.getId()).orElseThrow();
        assertThat(failedPub.getUploadStatus()).isEqualTo("FAILED");
        assertThat(failedPub.getUploadError()).isEqualTo("interrupted, please republish");

        // Republish should succeed and reuse the row
        PublishRequest req = new PublishRequest(
            List.of(PublishTarget.YOUTUBE),
            "Republish After Interrupted",
            "Recovering from interrupted upload"
        );

        PublishResponse resp = publishService.publish(projectId, req, producerId);
        assertThat(resp.uploadStatus()).isEqualTo("PENDING");

        awaitUploadStatus(() -> publicationRepository.findById(pub.getId()), "UPLOADED");

        Publication recovered = publicationRepository.findById(pub.getId()).orElseThrow();
        assertThat(recovered.getId()).isEqualTo(pub.getId());
        assertThat(recovered.getUploadStatus()).isEqualTo("UPLOADED");
        assertThat(recovered.getUploadError()).isNull();
    }

    @Test
    void RF08_ENABLED_WITHOUT_KEY_FAILS_STARTUP() {
        new org.springframework.boot.test.context.runner.ApplicationContextRunner()
            .withConfiguration(org.springframework.boot.autoconfigure.AutoConfigurations.of(
                org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration.class
            ))
            .withUserConfiguration(YoutubeProperties.class)
            .withPropertyValues("app.youtube.enabled=true", "app.youtube.token-key=")
            .run(context -> {
                assertThat(context).hasFailed();
                assertThat(context.getStartupFailure())
                    .hasRootCauseInstanceOf(IllegalStateException.class)
                    .hasRootCauseMessage("app.youtube.enabled is true but YOUTUBE_TOKEN_KEY is not configured");
            });
    }

    @Test
    void RF08_LEGACY_TOKEN_DECRYPTABLE() throws Exception {
        String testKey = "0123456789abcdef0123456789abcdef";
        byte[] keyBytes = java.security.MessageDigest.getInstance("SHA-256").digest(testKey.getBytes(StandardCharsets.UTF_8));
        javax.crypto.SecretKey rawKey = new javax.crypto.spec.SecretKeySpec(keyBytes, "AES");

        // Encrypt with old raw/legacy key
        byte[] iv = new byte[12];
        new java.security.SecureRandom().nextBytes(iv);
        javax.crypto.Cipher legacyCipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        legacyCipher.init(javax.crypto.Cipher.ENCRYPT_MODE, rawKey, new javax.crypto.spec.GCMParameterSpec(128, iv));
        byte[] cipherText = legacyCipher.doFinal("legacy-secret-refresh-token".getBytes(StandardCharsets.UTF_8));

        java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(iv.length + cipherText.length);
        buf.put(iv);
        buf.put(cipherText);
        String legacyCiphertext = Base64.getEncoder().encodeToString(buf.array());

        // Decrypt using updated TokenEncryptionService with derived key fallback
        String decryptedLegacy = encryptionService.decrypt(legacyCiphertext);
        assertThat(decryptedLegacy).isEqualTo("legacy-secret-refresh-token");

        // Also verify newly encrypted tokens work with derived key
        String newlyEncrypted = encryptionService.encrypt("new-secret-refresh-token");
        String decryptedNew = encryptionService.decrypt(newlyEncrypted);
        assertThat(decryptedNew).isEqualTo("new-secret-refresh-token");
    }

    @Test
    void RF08_SCHEMA_VALIDATION_FAILS_WITHOUT_V27() throws Exception {
        try (EmbeddedPostgres isolatedPg = EmbeddedPostgres.builder().start()) {
            javax.sql.DataSource ds = isolatedPg.getPostgresDatabase();

            // Run Flyway only up to V22 (before V27)
            org.flywaydb.core.Flyway flywayV22 = org.flywaydb.core.Flyway.configure()
                .dataSource(ds)
                .locations("classpath:db/migration")
                .target("22")
                .load();
            flywayV22.migrate();

            // Populate auth-v2 schema so auth entities pass validation
            org.flywaydb.core.Flyway flywayAuth = org.flywaydb.core.Flyway.configure()
                .dataSource(ds)
                .locations("classpath:db/auth-v2-e2e")
                .table("flyway_auth_history")
                .baselineOnMigrate(true)
                .load();
            flywayAuth.migrate();

            // V28 (collaboration, 22/11/2026) is applied by script so that only V27 is missing here.
            new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                new org.springframework.core.io.ClassPathResource("db/migration/V28__collaboration_and_ai_settings.sql")).execute(ds);
            // V30 (workspace lifecycle), V31 (publication withdrawal), V34 (workspace applications), V38 (file details), V39 (waiting seats) and V37
            // (curriculum requirement, a column of clip_projects, which is checked before publications) too; their DO
            // blocks are sent whole, not split on ";".
            for (String later : List.of("V30__workspace_lifecycle.sql", "V31__publication_withdrawal.sql", "V34__workspace_applications.sql",
                    "V37__curriculum_requirement.sql", "V38__clip_file_and_comment_attachment.sql", "V39__workspace_pending_members.sql")) {
                org.springframework.jdbc.datasource.init.ResourceDatabasePopulator script = new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                    new org.springframework.core.io.ClassPathResource("db/migration/" + later));
                script.setSeparator(org.springframework.jdbc.datasource.init.ScriptUtils.EOF_STATEMENT_SEPARATOR);
                script.execute(ds);
            }

            // Try validating JPA schema without V27 -> must fail because publications table is missing V27 columns
            org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean emfb =
                new org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean();
            emfb.setDataSource(ds);
            emfb.setPackagesToScan("com.stemotion");
            emfb.setJpaVendorAdapter(new org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter());
            Map<String, Object> props = new HashMap<>();
            props.put("jakarta.persistence.schema-generation.database.action", "validate");
            props.put("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect");
            emfb.setJpaPropertyMap(props);

            assertThatThrownBy(emfb::afterPropertiesSet)
                .satisfies(ex -> {
                    String msg = ex.getMessage();
                    Throwable cause = ex.getCause();
                    while (cause != null) {
                        msg += " " + cause.getMessage();
                        cause = cause.getCause();
                    }
                    assertThat(msg).containsIgnoringCase("publications");
                });

            // Now apply V27
            org.flywaydb.core.Flyway flywayV27 = org.flywaydb.core.Flyway.configure()
                .dataSource(ds)
                .locations("classpath:db/migration")
                .target("27")
                .load();
            flywayV27.migrate();
            // The entities of today also map a column V36 adds to a table V1 created.
            new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                new org.springframework.core.io.ClassPathResource("db/migration/V36__scene_lineage.sql")).execute(ds);

            // Re-validate JPA schema with V27 applied -> must succeed
            org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean emfb2 =
                new org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean();
            emfb2.setDataSource(ds);
            emfb2.setPackagesToScan("com.stemotion");
            emfb2.setJpaVendorAdapter(new org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter());
            emfb2.setJpaPropertyMap(props);

            emfb2.afterPropertiesSet();
            assertThat(emfb2.getObject()).isNotNull();
            emfb2.destroy();
        }
    }

}
