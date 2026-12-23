package com.stemotion.domain.workspace;

import com.stemotion.core.enums.StemEnums.MemberStatus;
import com.stemotion.core.enums.StemEnums.SceneType;
import com.stemotion.core.enums.StemEnums.ScriptStatus;
import com.stemotion.core.enums.StemEnums.StemSubject;
import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.core.enums.StemEnums.WorkspaceStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.core.security.WorkspaceAccess;
import com.stemotion.domain.auth.entity.SystemRole;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.repository.UserRepository;
import com.stemotion.domain.auth.service.AuthService;
import com.stemotion.domain.collab.repository.ContributionEventRepository;
import com.stemotion.domain.collab.repository.ProjectMemberRepository;
import com.stemotion.domain.collab.service.ContributionService;
import com.stemotion.domain.production.entity.Composition;
import com.stemotion.domain.production.repository.RenderJobRepository;
import com.stemotion.domain.production.service.ClipArtifactService;
import com.stemotion.domain.production.service.CompositionService;
import com.stemotion.domain.production.service.RenderService;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.project.repository.StatusHistoryRepository;
import com.stemotion.domain.project.service.StatusHistoryService;
import com.stemotion.domain.review.dto.FeedbackDtos.FeedbackRequest;
import com.stemotion.domain.review.repository.FeedbackCommentRepository;
import com.stemotion.domain.review.service.FeedbackService;
import com.stemotion.domain.review.service.ReviewIndependenceGuard;
import com.stemotion.domain.script.dto.ScriptDtos.CreateScriptRequest;
import com.stemotion.domain.script.dto.ScriptDtos.ReviewDecisionRequest;
import com.stemotion.domain.script.entity.Scene;
import com.stemotion.domain.script.entity.ScriptVersion;
import com.stemotion.domain.script.mapper.SceneMapper;
import com.stemotion.domain.script.mapper.ScenePropsValidator;
import com.stemotion.domain.script.repository.SceneRepository;
import com.stemotion.domain.script.repository.ScriptVersionRepository;
import com.stemotion.domain.script.service.ScriptService;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.ChangeWorkspaceStatusRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceRequest;
import com.stemotion.domain.workspace.entity.Workspace;
import com.stemotion.domain.workspace.entity.WorkspaceMember;
import com.stemotion.domain.workspace.entity.WorkspaceRole;
import com.stemotion.domain.workspace.repository.WorkspaceMemberRepository;
import com.stemotion.domain.workspace.repository.WorkspaceRepository;
import com.stemotion.domain.workspace.service.WorkspaceGuard;
import com.stemotion.domain.workspace.service.WorkspaceService;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * BR-NEW-D on a real Postgres built by the Flyway migrations (V30 included): a workspace is never
 * deleted, moves between ACTIVE, INACTIVE and ARCHIVED under the administrator's rules, and is
 * read-only unless ACTIVE. The database itself refuses to delete a workspace that has projects.
 */
@DataJpaTest(properties = {
    "spring.flyway.enabled=true",
    "spring.flyway.locations=classpath:db/migration,classpath:db/auth-v2-e2e",
    "spring.jpa.hibernate.ddl-auto=validate",
    "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED) // each call commits its own transaction
class WorkspaceLifecyclePostgresTest {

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
    @Autowired com.stemotion.domain.production.repository.PublicationRepository publications;

    TransactionTemplate tx;
    WorkspaceService workspaceService;
    ScriptService scripts;
    FeedbackService feedback;

    User admin, writer, reviewer, producer;
    Workspace ws;

    @BeforeEach
    void wire() {
        tx = new TransactionTemplate(transactions);
        WorkspaceAccess access = new WorkspaceAccess(users, seats, projects, jobs, comments, projectMembers);
        AuthService auth = mock(AuthService.class);
        when(auth.findUserOrThrow(anyString())).thenAnswer(inv -> users.findById(inv.getArgument(0)).orElseThrow());
        StatusHistoryService statuses = new StatusHistoryService(history);
        workspaceService = new WorkspaceService(workspaces, seats, projects, users);
        scripts = new ScriptService(projects, versions, scenes,
            new SceneMapper(new com.fasterxml.jackson.databind.ObjectMapper(), new ScenePropsValidator()),
            auth, workspaceService, statuses, access, com.stemotion.domain.curriculum.CurriculumFixtures.CATALOG);
        ReflectionTestUtils.setField(scripts, "contributions", new ContributionService(events, access, users));
        ReflectionTestUtils.setField(scripts, "reviewGuard", new ReviewIndependenceGuard(events, history));

        CompositionService compositions = mock(CompositionService.class);
        Composition composition = Composition.builder().revision(1).build();
        composition.setId(UUID.randomUUID().toString());
        when(compositions.ensure(any(), any(), anyString())).thenReturn(composition);
        // The submitted composition has no narrated scenes, so it needs no synced captions.
        when(compositions.renderInput(any())).thenReturn(new CompositionService.RenderInput(composition, 1, List.of()));
        ClipArtifactService artifacts = mock(ClipArtifactService.class);
        when(artifacts.findCurrent(any(), anyString())).thenReturn(Optional.empty());
        feedback = new FeedbackService(comments, scenes, projects, scripts, auth, artifacts, statuses, compositions,
            mock(RenderService.class), com.stemotion.domain.review.service.ClipQaServiceStubs.passing(), publications);
        ReflectionTestUtils.setField(feedback, "workspaceAccess", access);

        admin = user("admin", SystemRole.ADMIN);
        writer = user("writer", SystemRole.USER);
        reviewer = user("reviewer", SystemRole.USER);
        producer = user("producer", SystemRole.USER);
        ws = workspaces.save(Workspace.builder().name("Lifecycle " + UUID.randomUUID()).createdBy(admin).build());
        seat(writer, WorkspaceRole.WRITER, true);
        seat(reviewer, WorkspaceRole.REVIEWER, false);
        seat(producer, WorkspaceRole.PRODUCER, false);
    }

    @Test
    @DisplayName("BR-NEW-D: V30 makes every existing and new workspace ACTIVE")
    void newWorkspacesStartActive() {
        assertThat(jdbc.queryForObject("select status from workspaces where id = ?", String.class, ws.getId())).isEqualTo("ACTIVE");
        assertThat(tx.execute(s -> workspaceService.findById(ws.getId())).status()).isEqualTo(WorkspaceStatus.ACTIVE);
        assertThatThrownBy(() -> jdbc.update("update workspaces set status = 'DELETED' where id = ?", ws.getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("BR-NEW-D: allowed transitions, reasons, and the audit columns of the last change")
    void transitionsAndReasons() {
        assertCode(() -> change(WorkspaceStatus.INACTIVE, " "), 400, "WORKSPACE_STATUS_REASON_REQUIRED");
        assertCode(() -> change(WorkspaceStatus.ACTIVE, "x"), 409, "WORKSPACE_TRANSITION_NOT_ALLOWED");

        var paused = change(WorkspaceStatus.INACTIVE, "Hết học kỳ 1");
        assertThat(paused.status()).isEqualTo(WorkspaceStatus.INACTIVE);
        assertThat(paused.statusReason()).isEqualTo("Hết học kỳ 1");
        assertThat(jdbc.queryForObject("select status_changed_by from workspaces where id = ?", String.class, ws.getId()))
            .isEqualTo(admin.getId());
        assertThat(paused.statusChangedAt()).isNotNull();

        // Back from a pause needs no reason; to ARCHIVED from either state needs one.
        assertThat(change(WorkspaceStatus.ACTIVE, null).status()).isEqualTo(WorkspaceStatus.ACTIVE);
        assertCode(() -> change(WorkspaceStatus.ARCHIVED, null), 400, "WORKSPACE_STATUS_REASON_REQUIRED");
        assertThat(change(WorkspaceStatus.ARCHIVED, "Tổ giải thể").status()).isEqualTo(WorkspaceStatus.ARCHIVED);

        // ARCHIVED goes back to ACTIVE only, with a reason (decision a of P0).
        assertCode(() -> change(WorkspaceStatus.INACTIVE, "x"), 409, "WORKSPACE_TRANSITION_NOT_ALLOWED");
        assertCode(() -> change(WorkspaceStatus.ACTIVE, ""), 400, "WORKSPACE_STATUS_REASON_REQUIRED");
        assertThat(change(WorkspaceStatus.ACTIVE, "Mở lại theo yêu cầu của khoa").status()).isEqualTo(WorkspaceStatus.ACTIVE);
        assertThat(workspaces.findById(ws.getId()).orElseThrow().getStatusReason()).isEqualTo("Mở lại theo yêu cầu của khoa");
    }

    @Test
    @DisplayName("BR-NEW-D: a workspace with a render running cannot be paused or archived")
    void aRunningRenderBlocksPauseAndArchive() {
        String project = draftScript();
        jdbc.update("update clip_projects set script_status = 'APPROVED', video_status = 'RENDERING' where id = ?", project);
        assertCode(() -> change(WorkspaceStatus.INACTIVE, "Hết học kỳ"), 409, "WORKSPACE_RENDER_RUNNING");
        assertCode(() -> change(WorkspaceStatus.ARCHIVED, "Đóng"), 409, "WORKSPACE_RENDER_RUNNING");
        jdbc.update("update clip_projects set video_status = 'NOT_RENDERED' where id = ?", project);
        assertThat(change(WorkspaceStatus.INACTIVE, "Hết học kỳ").status()).isEqualTo(WorkspaceStatus.INACTIVE);
    }

    @Test
    @DisplayName("BR-NEW-D: INACTIVE and ARCHIVED refuse every write with 409 WORKSPACE_READ_ONLY; reading stays open")
    void aReadOnlyWorkspaceRefusesWritesButKeepsReads() {
        String draft = draftScript();
        String submitted = draftScript();
        tx.executeWithoutResult(s -> scripts.submitForReview(submitted, writer.getId()));
        String clip = draftScript();
        jdbc.update("update clip_projects set script_status = 'APPROVED' where id = ?", clip);
        jdbc.update("update script_versions set status = 'APPROVED' where project_id = ?", clip);
        tx.executeWithoutResult(s -> feedback.submitForVideoReview(clip, producer.getId()));
        String note = tx.execute(s -> feedback.create(submitted, new FeedbackRequest(1.0, null, "Kiểm tra lại", null), reviewer.getId())).id();

        for (WorkspaceStatus status : List.of(WorkspaceStatus.INACTIVE, WorkspaceStatus.ARCHIVED)) {
            change(status, "Chỉ đọc");
            String code = WorkspaceGuard.READ_ONLY;
            assertCode(() -> tx.execute(s -> scripts.create(ws.getId(),
                new CreateScriptRequest("Mới", com.stemotion.domain.curriculum.CurriculumFixtures.MATH_12, null, List.of()), writer.getId())), 409, code);
            assertCode(() -> tx.execute(s -> scripts.submitForReview(draft, writer.getId())), 409, code);
            assertCode(() -> tx.execute(s -> scripts.approve(submitted, new ReviewDecisionRequest("ok"), reviewer.getId())), 409, code);
            assertCode(() -> tx.execute(s -> scripts.requestChanges(submitted, new ReviewDecisionRequest("sửa"), reviewer.getId())), 409, code);
            assertCode(() -> tx.executeWithoutResult(s -> feedback.approveVideo(clip, reviewer.getId(), "ok")), 409, code);
            assertCode(() -> tx.executeWithoutResult(s -> feedback.sendBackToProduction(clip, reviewer.getId(), "sửa")), 409, code);
            assertCode(() -> tx.execute(s -> feedback.create(submitted, new FeedbackRequest(2.0, null, "Thêm", null), reviewer.getId())), 409, code);
            assertCode(() -> tx.execute(s -> feedback.reply(note, "Trả lời", writer.getId())), 409, code);
            assertCode(() -> tx.execute(s -> feedback.resolve(note, writer.getId())), 409, code);
            assertCode(() -> tx.executeWithoutResult(s -> scripts.delete(draft, writer.getId())), 409, code);
            // Render start, retry and publish all begin with this lock.
            assertCode(() -> tx.execute(s -> scripts.lockOrThrow(clip)), 409, code);

            // A render callback and a cancel still get the project, so no result is lost.
            String callbackLocked = tx.execute(s -> scripts.lockIgnoringWorkspaceStatus(clip).getId());
            assertThat(callbackLocked).isEqualTo(clip);
            // Reading stays open: the project, its history and its notes.
            ScriptStatus readStatus = tx.execute(s -> scripts.findById(submitted).scriptStatus());
            List<?> readVersions = tx.execute(s -> scripts.findVersions(submitted));
            List<?> readNotes = tx.execute(s -> feedback.findByProject(submitted, null));
            assertThat(readStatus).isEqualTo(ScriptStatus.IN_REVIEW);
            assertThat(readVersions).isNotEmpty();
            assertThat(readNotes).isNotEmpty();
            assertThat(history.count()).isPositive();

            change(WorkspaceStatus.ACTIVE, "Mở lại");
        }
        // Nothing moved while it was read-only, and everything works again once ACTIVE.
        assertThat(projects.findById(submitted).orElseThrow().getScriptStatus()).isEqualTo(ScriptStatus.IN_REVIEW);
        assertThat(projects.findById(clip).orElseThrow().getVideoStatus()).isEqualTo(VideoStatus.IN_QA);
        tx.execute(s -> scripts.approve(submitted, new ReviewDecisionRequest("ok"), reviewer.getId()));
        assertThat(projects.findById(submitted).orElseThrow().getScriptStatus()).isEqualTo(ScriptStatus.APPROVED);
    }

    @Test
    @DisplayName("BR-NEW-D: the check also works on a project loaded outside the caller's transaction (voice sync)")
    void theCheckWorksOnADetachedProject() {
        String draft = draftScript();
        // Loaded in its own read-only transaction, as NarrationToolsService does: the workspace is
        // an uninitialised proxy once that transaction ends.
        ClipProject detached = scripts.getOrThrow(draft);
        assertThat(org.hibernate.Hibernate.isInitialized(detached.getWorkspace())).isFalse();
        scripts.requireActive(detached);

        change(WorkspaceStatus.INACTIVE, "Chỉ đọc");
        ClipProject paused = scripts.getOrThrow(draft);
        assertCode(() -> scripts.requireActive(paused), 409, WorkspaceGuard.READ_ONLY);
    }

    @Test
    @DisplayName("BR-NEW-D: seats can still be prepared while INACTIVE but are frozen once ARCHIVED, like the name")
    void seatsAreFrozenOnlyWhenArchived() {
        User extra = user("extra", SystemRole.USER);
        User later = user("later", SystemRole.USER);
        change(WorkspaceStatus.INACTIVE, "Chuẩn bị học kỳ mới");
        tx.execute(s -> workspaceService.addMember(ws.getId(), new AddMemberRequest(extra.getId(), WorkspaceRole.WRITER, false)));
        tx.execute(s -> workspaceService.update(ws.getId(), new WorkspaceRequest("Tổ mới", null, writer.getId(), null, null)));

        change(WorkspaceStatus.ARCHIVED, "Đóng tổ");
        String code = WorkspaceGuard.READ_ONLY;
        assertCode(() -> tx.execute(s -> workspaceService.addMember(ws.getId(),
            new AddMemberRequest(later.getId(), WorkspaceRole.WRITER, false))), 409, code);
        String extraSeat = seats.findByWorkspaceIdAndUserId(ws.getId(), extra.getId()).orElseThrow().getId();
        assertCode(() -> tx.executeWithoutResult(s -> workspaceService.removeMember(ws.getId(), extraSeat)), 409, code);
        assertCode(() -> tx.execute(s -> workspaceService.update(ws.getId(),
            new WorkspaceRequest("Đổi tên", null, writer.getId(), null, null))), 409, code);
        List<?> members = tx.execute(s -> workspaceService.findMembers(ws.getId()));
        assertThat(members).hasSize(4);
    }

    @Test
    @DisplayName("BR-NEW-D (V30): the database refuses to delete a workspace that has projects; nothing cascades")
    void theDatabaseRefusesToDeleteAWorkspaceWithProjects() {
        String project = draftScript();
        assertThatThrownBy(() -> jdbc.update("delete from workspaces where id = ?", ws.getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(projects.findById(project)).isPresent();
        assertThat(jdbc.queryForObject("select confdeltype from pg_constraint where contype = 'f' "
            + "and conrelid = 'clip_projects'::regclass and confrelid = 'workspaces'::regclass", String.class))
            .as("ON DELETE RESTRICT").isEqualTo("r");
    }

    @Test
    @DisplayName("BR-NEW-D: a status change waits for a render being started on one of its projects, then refuses")
    void aStatusChangeWaitsForAWriteInFlight() throws Exception {
        String project = draftScript();
        jdbc.update("update clip_projects set script_status = 'APPROVED' where id = ?", project);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // A render start holds the project and marks it RENDERING, but has not committed yet.
            Future<?> render = pool.submit(() -> tx.executeWithoutResult(s -> {
                ClipProject p = scripts.lockOrThrow(project);
                p.setVideoStatus(VideoStatus.RENDERING);
                projects.saveAndFlush(p);
                locked.countDown();
                await(release);
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            Future<Throwable> archive = pool.submit(() -> {
                try {
                    change(WorkspaceStatus.ARCHIVED, "Đóng");
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            });
            Thread.sleep(700);
            assertThat(archive.isDone()).as("the status change waits for the write holding the workspace row").isFalse();
            release.countDown();
            render.get(10, TimeUnit.SECONDS);
            assertThat(archive.get(10, TimeUnit.SECONDS)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getCode()).isEqualTo("WORKSPACE_RENDER_RUNNING"));
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
        assertThat(workspaces.findById(ws.getId()).orElseThrow().getStatus()).isEqualTo(WorkspaceStatus.ACTIVE);
    }

    @Test
    @DisplayName("BR-NEW-D: a status change locks only the workspace row; a project held without a write does not stop it, nor do writes stop each other")
    void aStatusChangeIsNotHeldUpByProjectsThatAreNotBeingWritten() throws Exception {
        String held = draftScript();
        String other = draftScript();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // A render callback holds a project without the workspace check (allowed in read-only).
            Future<?> callback = pool.submit(() -> tx.executeWithoutResult(s -> {
                scripts.lockIgnoringWorkspaceStatus(held);
                locked.countDown();
                await(release);
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

            // Before Phase B this waited for every project row (5 s, then PROJECT_BUSY).
            long start = System.nanoTime();
            assertThat(change(WorkspaceStatus.INACTIVE, "Hết học kỳ").status()).isEqualTo(WorkspaceStatus.INACTIVE);
            assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)).isLessThan(3000);
            change(WorkspaceStatus.ACTIVE, null);
            release.countDown();
            callback.get(10, TimeUnit.SECONDS);

            // Two writes on two projects share the workspace row: neither waits for the other.
            CountDownLatch first = new CountDownLatch(1);
            CountDownLatch done = new CountDownLatch(1);
            Future<?> writeA = pool.submit(() -> tx.executeWithoutResult(s -> {
                scripts.lockOrThrow(held);
                first.countDown();
                await(done);
            }));
            assertThat(first.await(10, TimeUnit.SECONDS)).isTrue();
            String writeB = tx.execute(s -> scripts.lockOrThrow(other).getId());
            assertThat(writeB).isEqualTo(other);
            done.countDown();
            writeA.get(10, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("BR-NEW-D: a write that arrives during a status change waits for it and then sees the new status")
    void aWriteDuringAStatusChangeSeesTheNewStatus() throws Exception {
        String project = draftScript();
        CountDownLatch changed = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // The status change has run but not committed: it holds the workspace row.
            Future<?> pause = pool.submit(() -> tx.executeWithoutResult(s -> {
                workspaceService.changeStatus(ws.getId(), new ChangeWorkspaceStatusRequest(WorkspaceStatus.INACTIVE, "Tạm ngưng"),
                    admin.getId());
                changed.countDown();
                await(commit);
            }));
            assertThat(changed.await(10, TimeUnit.SECONDS)).isTrue();
            Future<Throwable> write = pool.submit(() -> {
                try {
                    tx.execute(s -> scripts.lockOrThrow(project));
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            });
            Thread.sleep(700);
            assertThat(write.isDone()).as("the write waits for the status change").isFalse();
            commit.countDown();
            pause.get(10, TimeUnit.SECONDS);
            assertThat(write.get(10, TimeUnit.SECONDS)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getCode()).isEqualTo(WorkspaceGuard.READ_ONLY));
        } finally {
            commit.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("BR-NEW-D: a pre-check in a read-only transaction reads the status without a lock (no FOR SHARE error)")
    void aPreCheckInAReadOnlyTransactionTakesNoLock() {
        String project = draftScript();
        TransactionTemplate readOnly = new TransactionTemplate(transactions);
        readOnly.setReadOnly(true);
        readOnly.executeWithoutResult(s -> {
            scripts.requireActive(projects.findById(project).orElseThrow());
            scripts.requireWritableWorkspaceOfProject(project);
        });
        change(WorkspaceStatus.INACTIVE, "Chỉ đọc");
        assertCode(() -> readOnly.executeWithoutResult(s -> scripts.requireActive(projects.findById(project).orElseThrow())),
            409, WorkspaceGuard.READ_ONLY);
    }

    // ------------------------------------------------------------------ fixtures

    private com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceResponse change(WorkspaceStatus to, String reason) {
        return tx.execute(s -> workspaceService.changeStatus(ws.getId(), new ChangeWorkspaceStatusRequest(to, reason), admin.getId()));
    }

    private String draftScript() {
        return tx.execute(s -> {
            ClipProject project = projects.save(ClipProject.builder().title("Kịch bản " + UUID.randomUUID())
                .subject(StemSubject.Physics).owner(writer).workspace(ws).build());
            ScriptVersion version = versions.save(ScriptVersion.builder().versionNo(1).title(project.getTitle())
                .status(ScriptStatus.DRAFT).isCurrent(true).project(project).createdBy(writer).build());
            scenes.save(Scene.builder().scriptVersion(version).sceneType(SceneType.TITLE_HERO).title("Mở đầu")
                .narration("Lời dẫn").props("{}").orderNo(1).build());
            return project.getId();
        });
    }

    private User user(String name, SystemRole role) {
        return users.save(User.builder().fullName(name).email(name + "-" + UUID.randomUUID() + "@test.invalid")
            .systemRole(role).status(User.UserStatus.ACTIVE).build());
    }

    private WorkspaceMember seat(User user, WorkspaceRole role, boolean leader) {
        return seats.save(WorkspaceMember.builder().workspace(ws).user(user).role(role).isLeader(leader)
            .status(MemberStatus.ACTIVE).build());
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(20, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void assertCode(Runnable call, int status, String code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getStatus().value()).isEqualTo(status);
            if (code != null) assertThat(ex.getCode()).isEqualTo(code);
        });
    }
}
