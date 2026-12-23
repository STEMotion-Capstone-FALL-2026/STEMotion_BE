package com.stemotion.domain.production;

import com.stemotion.core.enums.StemEnums.MemberStatus;
import com.stemotion.core.enums.StemEnums.SceneType;
import com.stemotion.core.enums.StemEnums.ScriptStatus;
import com.stemotion.core.enums.StemEnums.StemSubject;
import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.core.security.WorkspaceAccess;
import com.stemotion.domain.auth.entity.SystemRole;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.repository.UserRepository;
import com.stemotion.domain.auth.service.AuthService;
import com.stemotion.domain.collab.repository.ContributionEventRepository;
import com.stemotion.domain.collab.repository.ProjectMemberRepository;
import com.stemotion.domain.collab.service.ContributionService;
import com.stemotion.domain.production.dto.ProductionDtos.VideoFileResult;
import com.stemotion.domain.production.dto.ProductionDtos.WithdrawRequest;
import com.stemotion.domain.production.dto.ProductionDtos.WithdrawalEffects;
import com.stemotion.domain.production.dto.ProductionDtos.WithdrawResponse;
import com.stemotion.domain.production.dto.ProductionDtos.WithdrawnPublication;
import com.stemotion.domain.production.entity.Publication;
import com.stemotion.domain.production.repository.PublicationRepository;
import com.stemotion.domain.production.repository.PublishRecordRepository;
import com.stemotion.domain.production.repository.RenderJobRepository;
import com.stemotion.domain.production.service.ClipArtifactService;
import com.stemotion.domain.production.service.PublicationWithdrawalEffects;
import com.stemotion.domain.production.service.PublicationWithdrawalService;
import com.stemotion.domain.production.service.PublishService;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.entity.ProjectStatus;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.project.repository.StatusHistoryRepository;
import com.stemotion.domain.project.service.StatusHistoryService;
import com.stemotion.domain.review.repository.FeedbackCommentRepository;
import com.stemotion.domain.script.entity.Scene;
import com.stemotion.domain.script.entity.ScriptVersion;
import com.stemotion.domain.script.mapper.SceneMapper;
import com.stemotion.domain.script.mapper.ScenePropsValidator;
import com.stemotion.domain.script.repository.SceneRepository;
import com.stemotion.domain.script.repository.ScriptVersionRepository;
import com.stemotion.domain.script.service.ScriptService;
import com.stemotion.domain.workspace.entity.Workspace;
import com.stemotion.domain.workspace.entity.WorkspaceMember;
import com.stemotion.domain.workspace.entity.WorkspaceRole;
import com.stemotion.domain.workspace.repository.WorkspaceMemberRepository;
import com.stemotion.domain.workspace.repository.WorkspaceRepository;
import com.stemotion.domain.workspace.service.WorkspaceService;
import com.stemotion.domain.youtube.config.YoutubeProperties;
import com.stemotion.domain.youtube.repository.YoutubeChannelConnectionRepository;
import com.stemotion.domain.youtube.service.TokenEncryptionService;
import com.stemotion.domain.youtube.service.YoutubeUploadService;
import com.stemotion.integration.client.RenderServiceClient;
import com.stemotion.integration.client.RenderServiceClient.QuarantineOutcome;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * BR-NEW-E on a real Postgres built by the Flyway migrations (V31 included): a published clip is
 * withdrawn with a reason by a Reviewer of the project, the Leader or an Admin; WITHDRAWN is final;
 * the publication rows stay and carry who, when and why; the library drops the clip; a YouTube
 * video is flagged for removal by hand, including one whose upload was still in flight.
 */
@DataJpaTest(properties = {
    "spring.flyway.enabled=true",
    "spring.flyway.locations=classpath:db/migration,classpath:db/auth-v2-e2e",
    "spring.jpa.hibernate.ddl-auto=validate",
    "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED) // each call commits its own transaction
class PublicationWithdrawalPostgresTest {

    private static EmbeddedPostgres postgres;

    private static synchronized EmbeddedPostgres postgres() throws Exception {
        if (postgres == null) postgres = EmbeddedPostgres.builder().start();
        return postgres;
    }

    @AfterAll
    static void stop() throws Exception {
        if (postgres != null) postgres.close();
        postgres = null;
    }

    @TestConfiguration
    static class Pg {
        @Bean
        DataSource dataSource() throws Exception {
            return postgres().getDatabase("postgres", "postgres", Map.of("stringtype", "unspecified"));
        }
    }

    @Autowired PlatformTransactionManager transactions;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired WorkspaceRepository workspaces;
    @Autowired WorkspaceMemberRepository seats;
    @Autowired ClipProjectRepository projects;
    @Autowired ScriptVersionRepository versions;
    @Autowired SceneRepository scenes;
    @Autowired RenderJobRepository jobs;
    @Autowired FeedbackCommentRepository comments;
    @Autowired ProjectMemberRepository projectMembers;
    @Autowired ContributionEventRepository events;
    @Autowired StatusHistoryRepository history;
    @Autowired PublicationRepository publications;
    @Autowired PublishRecordRepository records;

    TransactionTemplate tx;
    WorkspaceAccess access;
    StatusHistoryService statuses;
    ScriptService scripts;
    PublicationWithdrawalService withdrawals;
    User admin, writer, reviewer, producer, leader, outsider;
    Workspace ws;

    @BeforeEach
    void wire() {
        tx = new TransactionTemplate(transactions);
        access = new WorkspaceAccess(users, seats, projects, jobs, comments, projectMembers);
        AuthService auth = mock(AuthService.class);
        when(auth.findUserOrThrow(anyString())).thenAnswer(inv -> users.findById(inv.getArgument(0)).orElseThrow());
        statuses = new StatusHistoryService(history);
        WorkspaceService workspaceService = new WorkspaceService(workspaces, seats, projects, users);
        scripts = new ScriptService(projects, versions, scenes,
            new SceneMapper(new com.fasterxml.jackson.databind.ObjectMapper(), new ScenePropsValidator()),
            auth, workspaceService, statuses, access, com.stemotion.domain.curriculum.CurriculumFixtures.CATALOG);
        withdrawals = new PublicationWithdrawalService(scripts, projects, publications, statuses, auth);
        ReflectionTestUtils.setField(withdrawals, "contributions", new ContributionService(events, access, users));

        admin = user("admin", SystemRole.ADMIN);
        writer = user("writer", SystemRole.USER);
        reviewer = user("reviewer", SystemRole.USER);
        producer = user("producer", SystemRole.USER);
        leader = user("leader", SystemRole.USER);
        outsider = user("outsider", SystemRole.USER);
        ws = workspaces.save(Workspace.builder().name("Withdrawal " + UUID.randomUUID()).createdBy(admin).build());
        seat(writer, WorkspaceRole.WRITER, false);
        seat(reviewer, WorkspaceRole.REVIEWER, false);
        seat(producer, WorkspaceRole.PRODUCER, false);
        // D08: the Leader also writes; the Leader flag, not the role, lets them withdraw.
        seat(leader, WorkspaceRole.WRITER, true);
    }

    @Test
    @DisplayName("BR-NEW-E: a published clip is withdrawn with its reason; rows stay, history and contribution are written, the library drops it")
    void aPublishedClipIsWithdrawnWithItsReasonAndHistory() {
        String project = published();
        String clip = clipOf(project);
        String library = publication(project, clip, "INTERNAL_LIBRARY", null, null);
        String youtube = publication(project, clip, "YOUTUBE", "UPLOADED", "https://www.youtube.com/watch?v=TEST_ONLY");
        assertThat(libraryCount()).isEqualTo(1);

        WithdrawResponse response = tx.execute(s -> withdrawals.withdraw(project,
            new WithdrawRequest("  Sai công thức ở cảnh 3  "), reviewer.getId()));

        assertThat(response.videoStatus()).isEqualTo(VideoStatus.WITHDRAWN);
        assertThat(response.reason()).isEqualTo("Sai công thức ở cảnh 3");
        WithdrawnPublication onYoutube = response.publications().stream()
            .filter(p -> p.platform().equals("YOUTUBE")).findFirst().orElseThrow();
        WithdrawnPublication inLibrary = response.publications().stream()
            .filter(p -> p.platform().equals("INTERNAL_LIBRARY")).findFirst().orElseThrow();
        assertThat(onYoutube.uploadStatus()).isEqualTo(PublicationWithdrawalService.YOUTUBE_MANUAL_REQUIRED);
        assertThat(onYoutube.externalUrl()).isEqualTo("https://www.youtube.com/watch?v=TEST_ONLY");
        assertThat(onYoutube.manualActionRequired()).isTrue();
        assertThat(inLibrary.manualActionRequired()).isFalse();

        assertThat(jdbc.queryForObject("select video_status from clip_projects where id = ?", String.class, project))
            .isEqualTo("WITHDRAWN");
        // Both rows are kept (UNIQUE(project_id, platform) still holds), each with who, when and why.
        List<Map<String, Object>> rows = jdbc.queryForList(
            "select id::text as id, withdrawn_at, withdrawn_by, withdraw_reason, upload_status from publications where project_id = ?", project);
        assertThat(rows).hasSize(2);
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.get("withdrawn_at")).isNotNull();
            assertThat(row.get("withdrawn_by")).isEqualTo(reviewer.getId());
            assertThat(row.get("withdraw_reason")).isEqualTo("Sai công thức ở cảnh 3");
        });
        assertThat(rows.stream().filter(r -> r.get("id").equals(youtube)).findFirst().orElseThrow().get("upload_status"))
            .isEqualTo("WITHDRAW_MANUAL_REQUIRED");
        assertThat(rows.stream().filter(r -> r.get("id").equals(library)).findFirst().orElseThrow().get("upload_status"))
            .isNull();

        // History: a PIPELINE_TRANSITION PUBLISHED -> WITHDRAWN with the reason and the actor (decision e).
        Map<String, Object> event = jdbc.queryForMap("select event_type, from_status, to_status, reason, changed_by "
            + "from status_histories where project_id = ? and to_status = 'WITHDRAWN'", project);
        assertThat(event.get("event_type")).isEqualTo("PIPELINE_TRANSITION");
        assertThat(event.get("from_status")).isEqualTo("PUBLISHED");
        assertThat(event.get("reason")).isEqualTo("Sai công thức ở cảnh 3");
        assertThat(event.get("changed_by")).isEqualTo(reviewer.getId());
        Integer contributions = jdbc.queryForObject("select count(*) from contribution_events where project_id = ? "
            + "and event_type = 'PUBLICATION_WITHDRAWN' and actor_id = ?", Integer.class, project, reviewer.getId());
        assertThat(contributions).isEqualTo(1);

        // The internal library no longer lists, finds or offers filters for the clip.
        assertThat(libraryCount()).isZero();
        Boolean entryFound = tx.execute(s -> publications.findLibraryEntry(project,
            Publication.Platform.INTERNAL_LIBRARY, VideoStatus.PUBLISHED).isPresent());
        assertThat(entryFound).isFalse();
        List<StemSubject> subjects = tx.execute(s -> publications.findLibrarySubjects(
            Publication.Platform.INTERNAL_LIBRARY, VideoStatus.PUBLISHED));
        assertThat(subjects).isEmpty();
    }

    @Test
    @DisplayName("BR-NEW-E: a reason is required, and nothing changes without one")
    void aReasonIsRequired() {
        String project = published();
        publication(project, clipOf(project), "INTERNAL_LIBRARY", null, null);

        assertCode(() -> tx.execute(s -> withdrawals.withdraw(project, null, reviewer.getId())), 400,
            PublicationWithdrawalService.REASON_REQUIRED);
        assertCode(() -> tx.execute(s -> withdrawals.withdraw(project, new WithdrawRequest(null), reviewer.getId())), 400,
            PublicationWithdrawalService.REASON_REQUIRED);
        assertCode(() -> tx.execute(s -> withdrawals.withdraw(project, new WithdrawRequest("   "), reviewer.getId())), 400,
            PublicationWithdrawalService.REASON_REQUIRED);
        assertCode(() -> tx.execute(s -> withdrawals.withdraw(project, new WithdrawRequest("x".repeat(2001)), reviewer.getId())),
            400, PublicationWithdrawalService.REASON_REQUIRED);

        assertThat(jdbc.queryForObject("select video_status from clip_projects where id = ?", String.class, project))
            .isEqualTo("PUBLISHED");
        assertThat(jdbc.queryForObject("select count(*) from publications where project_id = ? and withdrawn_at is not null",
            Integer.class, project)).isZero();
        assertThat(libraryCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("BR-NEW-E: only a published clip is withdrawn, once; WITHDRAWN only leads to archiving")
    void onlyAPublishedClipIsWithdrawnAndOnlyOnce() {
        String approved = published();
        jdbc.update("update clip_projects set video_status = 'APPROVED' where id = ?", approved);
        assertCode(() -> tx.execute(s -> withdrawals.withdraw(approved, new WithdrawRequest("Sai"), admin.getId())), 409,
            PublicationWithdrawalService.NOT_PUBLISHED);

        String project = published();
        tx.execute(s -> withdrawals.withdraw(project, new WithdrawRequest("Sai số liệu"), admin.getId()));
        assertCode(() -> tx.execute(s -> withdrawals.withdraw(project, new WithdrawRequest("Lần nữa"), admin.getId())), 409,
            PublicationWithdrawalService.WITHDRAWN);
        ProjectStatus pipeline = tx.execute(s -> projects.findById(project).orElseThrow().getPipelineStatus());
        assertThat(pipeline).isEqualTo(ProjectStatus.WITHDRAWN);

        // The way to fix a withdrawn clip: archive the project (and start a new one).
        tx.executeWithoutResult(s -> scripts.delete(project, writer.getId()));
        ProjectStatus archived = tx.execute(s -> projects.findById(project).orElseThrow().getPipelineStatus());
        assertThat(archived).isEqualTo(ProjectStatus.ARCHIVED);
        assertCode(() -> tx.execute(s -> withdrawals.withdraw(project, new WithdrawRequest("Sai"), admin.getId())), 409,
            PublicationWithdrawalService.WITHDRAWN);
    }

    @Test
    @DisplayName("BR-NEW-E: the publication history of a withdrawn clip says who withdrew it, when and why, and has no embed code")
    void theHistoryOfAWithdrawnClipCarriesTheWithdrawal() {
        String project = published();
        String record = UUID.randomUUID().toString();
        jdbc.update("insert into publish_records(id, created_at, updated_at, project_id, published_by, targets, title, lms_embed_code) "
            + "values (?, now(), now(), ?, ?, 'LMS', 'Clip', '<iframe src=\"https://127.0.0.1/TEST_ONLY\"></iframe>')",
            record, project, producer.getId());
        PublishService publishing = new PublishService(records, projects, scripts, mock(AuthService.class),
            mock(com.stemotion.domain.review.service.ClipQaService.class), publications,
            mock(ClipArtifactService.class), new com.fasterxml.jackson.databind.ObjectMapper());
        ReflectionTestUtils.setField(publishing, "statusHistories", history);

        var before = tx.execute(s -> publishing.findByProject(project)).get(0);
        assertThat(before.lmsEmbedCode()).contains("iframe");
        assertThat(before.withdrawnAt()).isNull();
        assertThat(before.withdrawReason()).isNull();

        tx.execute(s -> withdrawals.withdraw(project, new WithdrawRequest("Sai đơn vị ở cảnh 2"), reviewer.getId()));

        var after = tx.execute(s -> publishing.findByProject(project)).get(0);
        assertThat(after.lmsEmbedCode()).isNull();
        assertThat(after.withdrawnAt()).isNotNull();
        assertThat(after.withdrawnByName()).isEqualTo(reviewer.getFullName());
        assertThat(after.withdrawReason()).isEqualTo("Sai đơn vị ở cảnh 2");
    }

    @Test
    @DisplayName("BR-NEW-E: a published clip of an archived project is withdrawn without reopening the project")
    void anArchivedProjectsClipIsWithdrawn() {
        String project = published();
        String library = publication(project, clipOf(project), "INTERNAL_LIBRARY", null, null);
        jdbc.update("update clip_projects set archived = true where id = ?", project);

        tx.execute(s -> withdrawals.withdraw(project, new WithdrawRequest("Nội dung lỗi thời"), reviewer.getId()));

        ClipProject after = tx.execute(s -> projects.findById(project).orElseThrow());
        assertThat(after.getVideoStatus()).isEqualTo(VideoStatus.WITHDRAWN);
        assertThat(after.getArchived()).isTrue();
        assertThat(after.getPipelineStatus()).isEqualTo(ProjectStatus.ARCHIVED);
        assertThat(jdbc.queryForObject("select withdraw_reason from publications where id::text = ?", String.class, library))
            .isEqualTo("Nội dung lỗi thời");
        // History keeps the clip's own change, not ARCHIVED -> ARCHIVED.
        Map<String, Object> event = jdbc.queryForMap("select from_status, to_status, reason, note "
            + "from status_histories where project_id = ? and to_status = 'WITHDRAWN'", project);
        assertThat(event.get("from_status")).isEqualTo("PUBLISHED");
        assertThat(event.get("reason")).isEqualTo("Nội dung lỗi thời");
        assertThat(event.get("note")).isEqualTo("Publication withdrawn (project archived)");
        assertCode(() -> tx.execute(s -> withdrawals.withdraw(project, new WithdrawRequest("Lần nữa"), reviewer.getId())), 409,
            PublicationWithdrawalService.WITHDRAWN);
    }

    @Test
    @DisplayName("BR-NEW-E: a Reviewer of the project, the Leader and an Admin withdraw; the Writer, the Producer and outsiders do not")
    void whoMayWithdraw() {
        String project = published();
        assertThat(access.canWithdrawPublication(project, reviewer.getId())).isTrue();
        assertThat(access.canWithdrawPublication(project, leader.getId())).isTrue();
        assertThat(access.canWithdrawPublication(project, admin.getId())).isTrue();
        assertThat(access.canWithdrawPublication(project, writer.getId())).isFalse();
        assertThat(access.canWithdrawPublication(project, producer.getId())).isFalse();
        assertThat(access.canWithdrawPublication(project, outsider.getId())).isFalse();
        // A missing project is left to the service (404), not refused here as 403.
        assertThat(access.canWithdrawPublication(UUID.randomUUID().toString(), writer.getId())).isTrue();
    }

    @Test
    @DisplayName("BR-NEW-E: an upload in flight is settled by the worker as withdrawn: on the channel → by hand; never started → nothing to do")
    void anUploadInFlightIsSettledAsWithdrawn() {
        String uploading = published();
        String uploadingPub = publication(uploading, clipOf(uploading), "YOUTUBE", "UPLOADING", null);
        String pending = published();
        String pendingPub = publication(pending, clipOf(pending), "YOUTUBE", "PENDING", null);
        String failed = published();
        String failedPub = publication(failed, clipOf(failed), "YOUTUBE", "FAILED", null);

        WithdrawResponse inFlight = tx.execute(s -> withdrawals.withdraw(uploading, new WithdrawRequest("Sai"), reviewer.getId()));
        tx.execute(s -> withdrawals.withdraw(pending, new WithdrawRequest("Sai"), reviewer.getId()));
        WithdrawResponse nothingUploaded = tx.execute(s -> withdrawals.withdraw(failed, new WithdrawRequest("Sai"), reviewer.getId()));
        // While the worker still holds the upload, the response already warns about the channel.
        assertThat(inFlight.publications().get(0).uploadStatus()).isEqualTo("UPLOADING");
        assertThat(inFlight.publications().get(0).manualActionRequired()).isTrue();
        assertThat(nothingUploaded.publications().get(0).uploadStatus()).isEqualTo(PublicationWithdrawalService.YOUTUBE_WITHDRAWN);
        assertThat(nothingUploaded.publications().get(0).manualActionRequired()).isFalse();

        // The interrupted-upload sweep settles both under the row lock, without losing the withdrawal.
        YoutubeUploadService worker = new YoutubeUploadService(mock(YoutubeProperties.class), mock(TokenEncryptionService.class),
            mock(YoutubeChannelConnectionRepository.class), publications, records, projects, tx,
            new com.fasterxml.jackson.databind.ObjectMapper());
        worker.cleanupStaleUploads(LocalDateTime.now().plusMinutes(1));

        assertThat(uploadStatus(uploadingPub)).isEqualTo(PublicationWithdrawalService.YOUTUBE_MANUAL_REQUIRED);
        assertThat(uploadStatus(pendingPub)).isEqualTo(PublicationWithdrawalService.YOUTUBE_WITHDRAWN);
        assertThat(uploadStatus(failedPub)).isEqualTo(PublicationWithdrawalService.YOUTUBE_WITHDRAWN);
        Integer stillWithdrawn = jdbc.queryForObject("select count(*) from publications where id::text in (?, ?, ?) "
            + "and withdrawn_at is not null", Integer.class, uploadingPub, pendingPub, failedPub);
        assertThat(stillWithdrawn).isEqualTo(3);
    }

    @Test
    @DisplayName("BR-NEW-E: after the withdrawal the worker stops serving every file of the clip; a file another live clip uses is kept")
    void theEffectsBlockTheClipsWorkerFiles() {
        String project = published();
        String tag = project.substring(0, 8);
        String current = "http://worker.test:4000/videos/stem_" + tag + "_v2.mp4";
        String older = "https://tunnel.example/videos/stem_" + tag + "_v1.mp4?download=1";
        String minio = "https://minio.test/stemotion/stem_" + tag + ".mp4?X-Amz-Signature=secret";
        String shared = "http://worker.test:4000/videos/shared_" + tag + ".mp4";
        clipOf(project, current);
        renderJob(project, older);
        renderJob(project, minio);
        renderJob(project, shared);
        jdbc.update("update clip_projects set video_url = ? where id = ?", current, project);
        String other = published();
        clipOf(other, shared);
        tx.execute(s -> withdrawals.withdraw(project, new WithdrawRequest("Sai"), reviewer.getId()));

        RenderServiceClient worker = mock(RenderServiceClient.class);
        when(worker.quarantineVideo("stem_" + tag + "_v2.mp4")).thenReturn(QuarantineOutcome.BLOCKED);
        when(worker.quarantineVideo("stem_" + tag + "_v1.mp4")).thenReturn(QuarantineOutcome.NOT_FOUND);
        WithdrawalEffects effects = effects(worker, mock(YoutubeUploadService.class)).apply(project);

        assertThat(effects.videoFiles()).containsExactlyInAnyOrder(
            new VideoFileResult("stem_" + tag + "_v2.mp4", "BLOCKED"),
            new VideoFileResult("stem_" + tag + "_v1.mp4", "NOT_FOUND"),
            new VideoFileResult("shared_" + tag + ".mp4", "SHARED"),
            new VideoFileResult("stem_" + tag + ".mp4", "EXTERNAL"));
        assertThat(effects.videoFilesSettled()).isTrue();
        verify(worker, times(1)).quarantineVideo("stem_" + tag + "_v2.mp4");
        verify(worker, never()).quarantineVideo("shared_" + tag + ".mp4");

        // A worker that is down leaves the files to retry; once the other clip is withdrawn too, its file goes.
        RenderServiceClient down = mock(RenderServiceClient.class);
        when(down.quarantineVideo(org.mockito.ArgumentMatchers.anyString())).thenReturn(QuarantineOutcome.FAILED);
        tx.execute(s -> withdrawals.withdraw(other, new WithdrawRequest("Sai"), reviewer.getId()));
        WithdrawalEffects retried = effects(down, mock(YoutubeUploadService.class)).apply(project);
        assertThat(retried.videoFilesSettled()).isFalse();
        assertThat(retried.videoFiles()).contains(new VideoFileResult("shared_" + tag + ".mp4", "FAILED"));

        assertThat(PublicationWithdrawalEffects.workerFile("http://h/videos/a-b_1.mp4")).isEqualTo("a-b_1.mp4");
        assertThat(PublicationWithdrawalEffects.workerFile("http://h/videos/../a.mp4")).isNull();
        assertThat(PublicationWithdrawalEffects.workerFile("http://h/audio/a.mp4")).isNull();
        assertThat(PublicationWithdrawalEffects.workerFile("not a url")).isNull();
    }

    @Test
    @DisplayName("BR-NEW-E: after the withdrawal a YouTube video waiting for removal is hidden; a channel without the scope asks for a reconnect")
    void theEffectsHideTheYoutubeVideo() {
        String hidden = published();
        String hiddenPub = publication(hidden, clipOf(hidden), "YOUTUBE", "UPLOADED", "https://www.youtube.com/watch?v=a");
        String waiting = published();
        String waitingPub = publication(waiting, clipOf(waiting), "YOUTUBE", "UPLOADED", "https://www.youtube.com/watch?v=b");
        tx.execute(s -> withdrawals.withdraw(hidden, new WithdrawRequest("Sai"), reviewer.getId()));
        tx.execute(s -> withdrawals.withdraw(waiting, new WithdrawRequest("Sai"), reviewer.getId()));

        YoutubeUploadService youtube = mock(YoutubeUploadService.class);
        when(youtube.hideWithdrawnVideo(hiddenPub)).thenAnswer(inv -> {
            jdbc.update("update publications set upload_status = 'WITHDRAWN' where id::text = ?", hiddenPub);
            return new YoutubeUploadService.HideResult(YoutubeUploadService.HideOutcome.HIDDEN, null);
        });
        when(youtube.hideWithdrawnVideo(waitingPub)).thenAnswer(inv -> {
            jdbc.update("update publications set upload_error = ? where id::text = ?",
                YoutubeUploadService.RECONNECT_REQUIRED + ": connect again", waitingPub);
            return new YoutubeUploadService.HideResult(YoutubeUploadService.HideOutcome.RECONNECT_REQUIRED, "x");
        });
        PublicationWithdrawalEffects effects = effects(mock(RenderServiceClient.class), youtube);

        WithdrawnPublication done = effects.apply(hidden).publications().get(0);
        assertThat(done.uploadStatus()).isEqualTo(PublicationWithdrawalService.YOUTUBE_WITHDRAWN);
        assertThat(done.manualActionRequired()).isFalse();
        WithdrawnPublication reconnect = effects.apply(waiting).publications().get(0);
        assertThat(reconnect.uploadStatus()).isEqualTo(PublicationWithdrawalService.YOUTUBE_MANUAL_REQUIRED);
        assertThat(reconnect.manualActionRequired()).isTrue();
        assertThat(reconnect.reconnectRequired()).isTrue();

        // Applying again leaves a hidden video alone.
        effects.apply(hidden);
        verify(youtube, times(1)).hideWithdrawnVideo(hiddenPub);
    }

    @Test
    @DisplayName("BR-NEW-E: withdrawal effects apply to a withdrawn clip only")
    void effectsNeedAWithdrawnClip() {
        PublicationWithdrawalEffects effects = effects(mock(RenderServiceClient.class), mock(YoutubeUploadService.class));
        String project = published();
        assertCode(() -> effects.apply(project), 409, PublicationWithdrawalEffects.NOT_WITHDRAWN);
        assertCode(() -> effects.apply(UUID.randomUUID().toString()), 404, null);
    }

    @Test
    @DisplayName("BR-NEW-E: V31 lets the database hold WITHDRAWN and PUBLICATION_WITHDRAWN, and nothing else new")
    void theDatabaseAcceptsTheNewValuesOnly() {
        String project = published();
        jdbc.update("update clip_projects set video_status = 'WITHDRAWN' where id = ?", project);
        assertThatThrownBy(() -> jdbc.update("update clip_projects set video_status = 'REVOKED' where id = ?", project))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into contribution_events(id, project_id, actor_id, project_role, event_type) "
            + "values (?, ?, ?, 'REVIEWER', 'UNPUBLISHED')", UUID.randomUUID().toString(), project, reviewer.getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
        Integer constraints = jdbc.queryForObject("select count(*) from pg_constraint where conname in "
            + "('clip_projects_video_status_check', 'status_histories_from_check', 'status_histories_to_check', 'ck_contribution_type')",
            Integer.class);
        assertThat(constraints).isEqualTo(4);
    }

    @Test
    @DisplayName("The hand-applied production scripts V30 and V31 run cleanly, twice, on a database that already has them")
    void theProductionScriptsAreSafeToRunAgain() {
        String project = published();
        jdbc.update("update clip_projects set video_status = 'WITHDRAWN' where id = ?", project);
        for (int run = 0; run < 2; run++) {
            for (String script : List.of("V30_apply_production.sql", "V31_apply_production.sql")) {
                var populator = new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                    new org.springframework.core.io.FileSystemResource("docs/business-hardening/" + script));
                populator.setSeparator(org.springframework.jdbc.datasource.init.ScriptUtils.EOF_STATEMENT_SEPARATOR);
                populator.execute(jdbc.getDataSource());
            }
        }
        assertThat(jdbc.queryForObject("select video_status from clip_projects where id = ?", String.class, project))
            .isEqualTo("WITHDRAWN");
        Integer checks = jdbc.queryForObject("select count(*) from pg_constraint c join pg_attribute a "
            + "on a.attrelid = c.conrelid and a.attnum = c.conkey[1] where c.contype = 'c' and array_length(c.conkey, 1) = 1 "
            + "and c.conrelid = 'clip_projects'::regclass and a.attname = 'video_status'", Integer.class);
        assertThat(checks).isEqualTo(1);
        assertThat(jdbc.queryForObject("select confdeltype::text from pg_constraint where contype = 'f' "
            + "and conrelid = 'clip_projects'::regclass and confrelid = 'workspaces'::regclass", String.class)).isEqualTo("r");
    }

    // ------------------------------------------------------------------ fixtures

    /** A project whose approved script produced a clip that reached PUBLISHED. */
    private String published() {
        return tx.execute(s -> {
            ClipProject project = projects.save(ClipProject.builder().title("Clip " + UUID.randomUUID())
                .subject(StemSubject.Physics).owner(writer).workspace(ws)
                .scriptStatus(ScriptStatus.APPROVED).videoStatus(VideoStatus.PUBLISHED).build());
            ScriptVersion version = versions.save(ScriptVersion.builder().versionNo(1).title(project.getTitle())
                .status(ScriptStatus.APPROVED).isCurrent(true).project(project).createdBy(writer).build());
            scenes.save(Scene.builder().scriptVersion(version).sceneType(SceneType.TITLE_HERO).title("Mở đầu")
                .narration("Lời dẫn").props("{}").orderNo(1).build());
            return project.getId();
        });
    }

    private String clipOf(String project) {
        return clipOf(project, "https://127.0.0.1/TEST_ONLY-not-real.mp4");
    }

    private String clipOf(String project, String videoUrl) {
        String job = renderJob(project, null);
        String clip = UUID.randomUUID().toString();
        jdbc.update("insert into clips(id, render_job_id, video_url) values (?::uuid, ?, ?)", clip, job, videoUrl);
        return clip;
    }

    private String renderJob(String project, String videoUrl) {
        String version = jdbc.queryForObject("select id from script_versions where project_id = ?", String.class, project);
        String job = UUID.randomUUID().toString();
        jdbc.update("insert into render_jobs(id, created_at, updated_at, project_id, version_id, requested_by, status, resolution, fps, video_url) "
            + "values (?, current_timestamp, current_timestamp, ?, ?, ?, 'COMPLETED', 'RES_1080P', 30, ?)", job, project, version, producer.getId(), videoUrl);
        return job;
    }

    private PublicationWithdrawalEffects effects(RenderServiceClient worker, YoutubeUploadService youtube) {
        return new PublicationWithdrawalEffects(projects, publications, jdbc, worker, youtube);
    }

    private String publication(String project, String clip, String platform, String uploadStatus, String externalUrl) {
        String id = UUID.randomUUID().toString();
        jdbc.update("insert into publications(id, clip_id, publisher_id, platform, project_id, upload_status, external_url, "
            + "published_at, updated_at) values (?::uuid, ?::uuid, ?, ?, ?, ?, ?, now(), current_timestamp - interval '1 hour')",
            id, clip, producer.getId(), platform, project, uploadStatus, externalUrl);
        return id;
    }

    private long libraryCount() {
        Long count = tx.execute(s -> publications.findLibrary(Publication.Platform.INTERNAL_LIBRARY, VideoStatus.PUBLISHED,
            true, StemSubject.Physics, true, "", Pageable.unpaged()).getTotalElements());
        return count == null ? -1 : count;
    }

    private String uploadStatus(String publication) {
        return jdbc.queryForObject("select upload_status from publications where id::text = ?", String.class, publication);
    }

    private User user(String name, SystemRole role) {
        return users.save(User.builder().fullName(name).email(name + "-" + UUID.randomUUID() + "@test.invalid")
            .systemRole(role).status(User.UserStatus.ACTIVE).build());
    }

    private WorkspaceMember seat(User user, WorkspaceRole role, boolean leader) {
        return seats.save(WorkspaceMember.builder().workspace(ws).user(user).role(role).isLeader(leader)
            .status(MemberStatus.ACTIVE).build());
    }

    private static void assertCode(Runnable call, int status, String code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getStatus().value()).isEqualTo(status);
            if (code != null) assertThat(ex.getCode()).isEqualTo(code);
        });
    }
}
