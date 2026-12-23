package com.stemotion.domain.review;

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
import com.stemotion.domain.collab.entity.CollabEnums.ContributionType;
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
import com.stemotion.domain.review.repository.FeedbackCommentRepository;
import com.stemotion.domain.review.service.FeedbackService;
import com.stemotion.domain.review.service.ReviewIndependenceGuard;
import com.stemotion.domain.script.dto.ScriptDtos.ReviewDecisionRequest;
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
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * BR-NEW-B (the reviewer is never one of the makers) and BR-NEW-C (decisions on one project are
 * serialised by its row lock), on a real Postgres built by the Flyway migrations. Roles are
 * changed straight in the database to stand for any way round the role lock that nobody has
 * thought of yet: the guard must still refuse.
 */
@DataJpaTest(properties = {
    "spring.flyway.enabled=true",
    "spring.flyway.locations=classpath:db/migration,classpath:db/auth-v2-e2e",
    "spring.jpa.hibernate.ddl-auto=validate",
    "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED) // each call commits its own transaction
class ReviewIntegrityPostgresTest {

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
    ScriptService scripts;
    FeedbackService feedback;
    RenderService render;

    User admin, writer, reviewer1, reviewer2, producer;
    Workspace ws;

    @BeforeEach
    void wire() {
        tx = new TransactionTemplate(transactions);
        WorkspaceAccess access = new WorkspaceAccess(users, seats, projects, jobs, comments, projectMembers);
        AuthService auth = mock(AuthService.class);
        when(auth.findUserOrThrow(anyString())).thenAnswer(inv -> users.findById(inv.getArgument(0)).orElseThrow());
        StatusHistoryService statuses = new StatusHistoryService(history);
        ContributionService contributions = new ContributionService(events, access, users);
        ReviewIndependenceGuard guard = new ReviewIndependenceGuard(events, history);

        scripts = new ScriptService(projects, versions, scenes,
            new SceneMapper(new com.fasterxml.jackson.databind.ObjectMapper(), new ScenePropsValidator()),
            auth, new WorkspaceService(workspaces, seats, projects, users), statuses, access, com.stemotion.domain.curriculum.CurriculumFixtures.CATALOG);
        ReflectionTestUtils.setField(scripts, "contributions", contributions);
        ReflectionTestUtils.setField(scripts, "reviewGuard", guard);

        CompositionService compositions = mock(CompositionService.class);
        Composition composition = Composition.builder().revision(1).build();
        composition.setId(UUID.randomUUID().toString());
        when(compositions.ensure(any(), any(), anyString())).thenReturn(composition);
        when(compositions.renderInput(any())).thenReturn(new CompositionService.RenderInput(composition, 1, List.of()));
        ClipArtifactService artifacts = mock(ClipArtifactService.class);
        when(artifacts.findCurrent(any(), anyString())).thenReturn(Optional.empty());
        render = mock(RenderService.class);
        feedback = new FeedbackService(comments, scenes, projects, scripts, auth, artifacts, statuses, compositions, render,
            com.stemotion.domain.review.service.ClipQaServiceStubs.passing(), publications);
        ReflectionTestUtils.setField(feedback, "contributions", contributions);
        ReflectionTestUtils.setField(feedback, "workspaceAccess", access);
        ReflectionTestUtils.setField(feedback, "reviewGuard", guard);

        admin = user("admin", SystemRole.ADMIN);
        writer = user("writer", SystemRole.USER);
        reviewer1 = user("reviewer1", SystemRole.USER);
        reviewer2 = user("reviewer2", SystemRole.USER);
        producer = user("producer", SystemRole.USER);
        ws = workspaces.save(Workspace.builder().name("Review " + UUID.randomUUID()).createdBy(admin).build());
        seat(writer, WorkspaceRole.WRITER, true);
        seat(reviewer1, WorkspaceRole.REVIEWER, false);
        seat(reviewer2, WorkspaceRole.REVIEWER, false);
        seat(producer, WorkspaceRole.PRODUCER, false);
    }

    // ------------------------------------------------------------------ BR-NEW-B, scripts

    @Test
    @DisplayName("BR-NEW-B: the writer who submitted a script cannot decide on it, even after a role edited in the database")
    void writerCannotReviewOwnScriptThroughAChangedRole() {
        String project = submittedScript();
        setRole(writer, "REVIEWER");

        assertCode(() -> tx.executeWithoutResult(s -> scripts.approve(project, new ReviewDecisionRequest("ok"), writer.getId())),
            403, ReviewIndependenceGuard.CODE);
        assertCode(() -> tx.executeWithoutResult(s -> scripts.requestChanges(project, new ReviewDecisionRequest("sửa"), writer.getId())),
            403, ReviewIndependenceGuard.CODE);
        assertThat(projects.findById(project).orElseThrow().getScriptStatus()).isEqualTo(ScriptStatus.IN_REVIEW);

        tx.executeWithoutResult(s -> scripts.approve(project, new ReviewDecisionRequest("ok"), reviewer1.getId()));
        assertThat(projects.findById(project).orElseThrow().getScriptStatus()).isEqualTo(ScriptStatus.APPROVED);
    }

    @Test
    @DisplayName("BR-NEW-B: the reviewer who returned a script still reviews the next version (it is created in their name)")
    void reviewerWhoReturnedAScriptReviewsTheNextVersion() {
        String project = submittedScript();
        tx.executeWithoutResult(s -> scripts.requestChanges(project, new ReviewDecisionRequest("Thêm ví dụ"), reviewer1.getId()));
        assertThat(versions.findFirstByProjectIdAndIsCurrentTrue(project).orElseThrow().getCreatedBy().getId())
            .isEqualTo(reviewer1.getId());
        tx.executeWithoutResult(s -> scripts.submitForReview(project, writer.getId()));
        tx.executeWithoutResult(s -> scripts.approve(project, new ReviewDecisionRequest("ok"), reviewer1.getId()));
        assertThat(projects.findById(project).orElseThrow().getScriptStatus()).isEqualTo(ScriptStatus.APPROVED);
    }

    @Test
    @DisplayName("BR-NEW-B: an Admin who is a Reviewer of the project but submitted the script is refused; no admin exemption")
    void adminReviewerWhoSubmittedIsRefused() {
        seat(admin, WorkspaceRole.REVIEWER, false);
        String project = draftScript();
        // An administrator passes the WRITER check by bypass, so may submit; deciding is then barred.
        tx.executeWithoutResult(s -> scripts.submitForReview(project, admin.getId()));
        assertCode(() -> tx.executeWithoutResult(s -> scripts.approve(project, new ReviewDecisionRequest("ok"), admin.getId())),
            403, ReviewIndependenceGuard.CODE);
        // The owner is barred too, even though someone else submitted.
        setRole(writer, "REVIEWER");
        assertCode(() -> tx.executeWithoutResult(s -> scripts.approve(project, new ReviewDecisionRequest("ok"), writer.getId())),
            403, ReviewIndependenceGuard.CODE);
        tx.executeWithoutResult(s -> scripts.approve(project, new ReviewDecisionRequest("ok"), reviewer2.getId()));
    }

    // ------------------------------------------------------------------ BR-NEW-A, remove and add back

    @Test
    @DisplayName("BR-NEW-A: someone who acted comes back only with that role; someone who never acted may be re-seated")
    void addingBackAfterActivityKeepsTheRole() {
        WorkspaceService workspaceService = new WorkspaceService(workspaces, seats, projects, users);
        String project = submittedScript();
        tx.executeWithoutResult(s -> scripts.approve(project, new ReviewDecisionRequest("ok"), reviewer1.getId()));
        String seatId = seats.findByWorkspaceIdAndUserId(ws.getId(), reviewer1.getId()).orElseThrow().getId();
        tx.executeWithoutResult(s -> workspaceService.removeMember(ws.getId(), seatId));

        assertCode(() -> tx.executeWithoutResult(s -> workspaceService.addMember(ws.getId(),
                new com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberRequest(reviewer1.getId(), WorkspaceRole.WRITER, false))),
            409, "ROLE_HISTORY_CONFLICT");
        var back = tx.execute(s -> workspaceService.addMember(ws.getId(),
            new com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberRequest(reviewer1.getId(), WorkspaceRole.REVIEWER, false)));
        assertThat(back.role()).isEqualTo(WorkspaceRole.REVIEWER);

        // The writer's own activity (first version, submission) reads as WRITER.
        assertThat(seats.findActivityRoles(writer.getId(), ws.getId())).containsExactly("WRITER");
        // Never acted: a wrong role can still be corrected by removing and adding again.
        User fresh = user("fresh", SystemRole.USER);
        assertThat(seats.findActivityRoles(fresh.getId(), ws.getId())).isEmpty();
        var seated = tx.execute(s -> workspaceService.addMember(ws.getId(),
            new com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberRequest(fresh.getId(), WorkspaceRole.PRODUCER, false)));
        assertThat(seated.role()).isEqualTo(WorkspaceRole.PRODUCER);
    }

    // ------------------------------------------------------------------ BR-NEW-B, clips

    @Test
    @DisplayName("BR-NEW-B: the producer who sent a clip for review cannot approve it or send it back, even as a Reviewer")
    void producerCannotReviewOwnClip() {
        String project = clipInReview();
        setRole(producer, "REVIEWER");
        assertCode(() -> tx.executeWithoutResult(s -> feedback.approveVideo(project, producer.getId(), "ok")),
            403, ReviewIndependenceGuard.CODE);
        assertCode(() -> tx.executeWithoutResult(s -> feedback.sendBackToProduction(project, producer.getId(), "sửa")),
            403, ReviewIndependenceGuard.CODE);
        assertThat(projects.findById(project).orElseThrow().getVideoStatus()).isEqualTo(VideoStatus.IN_QA);

        // A reviewer who revised the composition is a maker too.
        jdbc.update("insert into contribution_events (id, project_id, actor_id, project_role, event_type, target_id, occurred_at, created_at, updated_at) "
            + "values (?, ?, ?, 'PRODUCER', ?, null, now(), now(), now())",
            UUID.randomUUID().toString(), project, reviewer2.getId(), ContributionType.COMPOSITION_REVISED.name());
        assertCode(() -> tx.executeWithoutResult(s -> feedback.approveVideo(project, reviewer2.getId(), "ok")),
            403, ReviewIndependenceGuard.CODE);

        tx.executeWithoutResult(s -> feedback.approveVideo(project, reviewer1.getId(), "ok"));
        assertThat(projects.findById(project).orElseThrow().getVideoStatus()).isEqualTo(VideoStatus.APPROVED);

        // An approved clip can be sent back while unpublished, by an independent reviewer only.
        assertCode(() -> tx.executeWithoutResult(s -> feedback.sendBackToProduction(project, producer.getId(), "sửa")),
            403, ReviewIndependenceGuard.CODE);
        assertThat(projects.findById(project).orElseThrow().getVideoStatus()).isEqualTo(VideoStatus.APPROVED);
        tx.executeWithoutResult(s -> feedback.sendBackToProduction(project, reviewer1.getId(), "Phụ đề lệch lời đọc"));
        assertThat(projects.findById(project).orElseThrow().getVideoStatus()).isEqualTo(VideoStatus.NOT_RENDERED);
        assertThat(jdbc.queryForList("select decision from status_histories where project_id = ? and event_type = 'REVIEW_DECISION' "
            + "order by created_at", String.class, project)).containsExactly("APPROVED", "REJECTED");
    }

    // ------------------------------------------------------------------ notes across script versions

    @Test
    @DisplayName("a scene note follows its scene into the version opened by the return, and never blocks the clip")
    void sceneNoteFollowsTheSceneAndDoesNotBlockTheClip() {
        String project = submittedScript();
        String noted = currentScene(project);
        String note = tx.execute(s -> feedback.create(project,
            new com.stemotion.domain.review.dto.FeedbackDtos.FeedbackRequest(null, noted, "Thiếu ví dụ", null), reviewer1.getId())).id();

        // Two returns: the note must follow the whole chain of copies, not only the first.
        for (String reason : List.of("Thêm ví dụ", "Thêm đơn vị")) {
            tx.executeWithoutResult(s -> scripts.requestChanges(project, new ReviewDecisionRequest(reason), reviewer1.getId()));
            String copy = currentScene(project);
            assertThat(copy).isNotEqualTo(noted);
            var seen = tx.execute(s -> feedback.findByProject(project, null));
            assertThat(seen).singleElement().satisfies(n -> {
                assertThat(n.sceneId()).isEqualTo(noted);
                assertThat(n.currentSceneId()).isEqualTo(copy);
            });
            tx.executeWithoutResult(s -> scripts.submitForReview(project, writer.getId()));
        }

        tx.executeWithoutResult(s -> scripts.approve(project, new ReviewDecisionRequest("ok"), reviewer1.getId()));
        tx.executeWithoutResult(s -> feedback.submitForVideoReview(project, producer.getId()));
        String pin = tx.execute(s -> feedback.create(project,
            new com.stemotion.domain.review.dto.FeedbackDtos.FeedbackRequest(2.0, null, "Chữ nhỏ", null), reviewer1.getId())).id();

        // A pin in the video still blocks; the note on the script, open as it is, does not.
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> feedback.approveVideo(project, reviewer1.getId(), "ok")))
            .isInstanceOf(ApiException.class).hasMessageContaining("1 open review note");
        tx.executeWithoutResult(s -> feedback.resolve(pin, reviewer1.getId()));
        tx.executeWithoutResult(s -> feedback.approveVideo(project, reviewer1.getId(), "ok"));
        assertThat(projects.findById(project).orElseThrow().getVideoStatus()).isEqualTo(VideoStatus.APPROVED);
        assertThat(comments.findById(note).orElseThrow().getStatus())
            .isEqualTo(com.stemotion.core.enums.StemEnums.FeedbackStatus.OPEN);
    }

    @Test
    @DisplayName("V36 links the scenes of versions saved before it, only where the content still matches")
    void migrationLinksExistingScenes() throws Exception {
        String project = submittedScript();
        String first = currentScene(project);
        for (int i = 0; i < 2; i++) {
            tx.executeWithoutResult(s -> scripts.requestChanges(project, new ReviewDecisionRequest("sửa"), reviewer1.getId()));
            tx.executeWithoutResult(s -> scripts.submitForReview(project, writer.getId()));
        }
        String third = currentScene(project);
        String unrelated = submittedScript();
        String unrelatedFirst = currentScene(unrelated);
        tx.executeWithoutResult(s -> scripts.requestChanges(unrelated, new ReviewDecisionRequest("sửa"), reviewer1.getId()));
        jdbc.update("update scenes set title='Viết lại', narration='Nội dung khác hẳn' where id=?", currentScene(unrelated));
        jdbc.update("update scenes set lineage_id=null");

        String sql = new String(new org.springframework.core.io.ClassPathResource("db/migration/V36__scene_lineage.sql")
            .getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        jdbc.execute(sql);
        jdbc.execute(sql);

        assertThat(lineage(third)).isEqualTo(first);
        assertThat(lineage(first)).isNull();
        assertThat(lineage(currentScene(unrelated))).isNull();
        assertThat(lineage(unrelatedFirst)).isNull();
    }

    // ------------------------------------------------------------------ version history

    @Test
    @DisplayName("editing one scene of a returned script shows that scene only, with what the reviewer asked for")
    void historyShowsOnlyTheEditedScene() {
        String project = threeScenes();
        tx.executeWithoutResult(s -> scripts.submitForReview(project, writer.getId()));
        String second = sceneIds(project).get(1);
        tx.executeWithoutResult(s -> feedback.create(project,
            new com.stemotion.domain.review.dto.FeedbackDtos.FeedbackRequest(null, second, "Thiếu ví dụ", null), reviewer1.getId()));
        tx.executeWithoutResult(s -> scripts.requestChanges(project, new ReviewDecisionRequest("Bổ sung ví dụ"), reviewer1.getId()));

        // Straight after the return nothing is different, although every scene has a new id.
        var untouched = lastChange(project);
        assertThat(untouched.changes()).isEmpty();
        assertThat(untouched.right().submittedAt()).isNull();

        saveScenes(project, list -> {
            list.get(1).setNarration("Ví dụ: bình giữ nhiệt");
            // Measured from the voice, for every scene: not something the writer rewrote.
            list.forEach(scene -> scene.setDurationInFrames(333));
        });
        tx.executeWithoutResult(s -> scripts.submitForReview(project, writer.getId()));

        var diff = lastChange(project);
        assertThat(diff.changes()).singleElement().satisfies(change -> {
            assertThat(change.beforeNo()).isEqualTo(2);
            assertThat(change.afterNo()).isEqualTo(2);
            assertThat(change.moved()).isFalse();
            assertThat(change.before().getNarration()).isEqualTo("Lời 2");
            assertThat(change.after().getNarration()).isEqualTo("Ví dụ: bình giữ nhiệt");
        });
        assertThat(diff.left().reviewNote()).isEqualTo("Bổ sung ví dụ");
        assertThat(diff.sceneNotes()).containsExactly(
            new com.stemotion.domain.script.dto.ScriptDtos.SceneNote(2, "Thiếu ví dụ"));
        assertThat(diff.left().submittedAt()).isNotNull().isBefore(diff.right().submittedAt());
    }

    @Test
    @DisplayName("adding, removing and moving a scene shows those scenes, not the ones that only shifted")
    void historyShowsAddedRemovedAndMovedScenes() {
        String project = threeScenes();
        returnForChanges(project);
        saveScenes(project, list -> list.add(0, sceneRequest(null, "Cảnh mới", "Lời mới")));
        assertThat(lastChange(project).changes()).singleElement().satisfies(change -> {
            assertThat(change.before()).isNull();
            assertThat(change.afterNo()).isEqualTo(1);
            assertThat(change.after().getTitle()).isEqualTo("Cảnh mới");
        });

        returnForChanges(project);
        saveScenes(project, list -> list.remove(1));
        assertThat(lastChange(project).changes()).singleElement().satisfies(change -> {
            assertThat(change.beforeNo()).isEqualTo(2);
            assertThat(change.before().getTitle()).isEqualTo("Cảnh 1");
            assertThat(change.after()).isNull();
        });

        // Now: Cảnh mới, Cảnh 2, Cảnh 3. The last one goes first.
        returnForChanges(project);
        saveScenes(project, list -> list.add(0, list.remove(2)));
        assertThat(lastChange(project).changes()).singleElement().satisfies(change -> {
            assertThat(change.moved()).isTrue();
            assertThat(change.beforeNo()).isEqualTo(3);
            assertThat(change.afterNo()).isEqualTo(1);
            assertThat(change.after().getTitle()).isEqualTo("Cảnh 3");
        });
    }

    private void returnForChanges(String project) {
        tx.executeWithoutResult(s -> scripts.submitForReview(project, writer.getId()));
        tx.executeWithoutResult(s -> scripts.requestChanges(project, new ReviewDecisionRequest("sửa"), reviewer1.getId()));
    }

    /** What the history window asks for: the newest version against the one before it. */
    private com.stemotion.domain.script.dto.ScriptDtos.VersionDiffResponse lastChange(String project) {
        return tx.execute(s -> {
            var history = scripts.findVersions(project);
            return scripts.diffVersions(project, history.get(1).id(), history.get(0).id());
        });
    }

    private String threeScenes() {
        String project = draftScript();
        saveScenes(project, list -> {
            list.clear();
            for (int i = 1; i <= 3; i++) list.add(sceneRequest("local-" + i, "Cảnh " + i, "Lời " + i));
        });
        return project;
    }

    /** Loads the draft, edits it and sends the whole scene list back, as the Writer studio does. */
    private void saveScenes(String project, java.util.function.Consumer<List<com.stemotion.domain.script.dto.SceneDtos.SceneRequest>> edit) {
        tx.executeWithoutResult(s -> {
            List<com.stemotion.domain.script.dto.SceneDtos.SceneRequest> list = new ArrayList<>();
            for (var scene : scripts.findById(project).scenes()) {
                var request = sceneRequest(scene.getId(), scene.getTitle(), scene.getNarration());
                request.setDurationInFrames(scene.getDurationInFrames());
                scene.getFlattenedProps().forEach(request::putProp);
                list.add(request);
            }
            edit.accept(list);
            scripts.updateDraft(project, new com.stemotion.domain.script.dto.ScriptDtos.UpdateScriptRequest(
                null, null, null, null, null, list, null));
        });
    }

    private static com.stemotion.domain.script.dto.SceneDtos.SceneRequest sceneRequest(String id, String title, String narration) {
        var request = new com.stemotion.domain.script.dto.SceneDtos.SceneRequest();
        request.setId(id == null ? "local-new" : id);
        request.setType(SceneType.TITLE_HERO);
        request.setTitle(title);
        request.setNarration(narration);
        request.setDurationInFrames(90);
        request.putProp("subtitle", "Phụ đề");
        request.putProp("subject", "Physics");
        request.putProp("gradeLevel", "Lớp 8");
        request.putProp("badgeText", "Nhiệt học");
        return request;
    }

    private List<String> sceneIds(String project) {
        return jdbc.queryForList("select s.id from scenes s join script_versions v on v.id=s.version_id "
            + "where v.project_id=? and v.is_current order by s.order_no", String.class, project);
    }

    private String currentScene(String project) {
        return jdbc.queryForObject("select s.id from scenes s join script_versions v on v.id=s.version_id "
            + "where v.project_id=? and v.is_current order by s.order_no limit 1", String.class, project);
    }

    private String lineage(String scene) {
        return jdbc.queryForObject("select lineage_id from scenes where id=?", String.class, scene);
    }

    // ------------------------------------------------------------------ BR-NEW-C

    @Test
    @DisplayName("BR-NEW-C: approve and request-changes at the same moment: exactly one wins, one decision in the history")
    void concurrentScriptDecisionsLeaveOneDecision() throws Exception {
        String project = submittedScript();
        List<Throwable> outcomes = race(
            () -> scripts.approve(project, new ReviewDecisionRequest("ok"), reviewer1.getId()),
            () -> scripts.requestChanges(project, new ReviewDecisionRequest("sửa"), reviewer2.getId()));

        assertThat(outcomes).filteredOn(t -> t == null).hasSize(1);
        assertThat(outcomes).filteredOn(t -> t != null).singleElement()
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(400));
        assertThat(decisions(project)).isEqualTo(1);
    }

    @Test
    @DisplayName("BR-NEW-C: a second decision waits for the first and then reads the state it left")
    void secondDecisionWaitsForTheLockAndSeesTheNewState() throws Exception {
        String project = submittedScript();
        CountDownLatch decided = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = pool.submit(() -> tx.executeWithoutResult(s -> {
                scripts.requestChanges(project, new ReviewDecisionRequest("sửa"), reviewer1.getId());
                decided.countDown();
                await(release);
            }));
            assertThat(decided.await(10, TimeUnit.SECONDS)).isTrue();
            Future<Throwable> second = pool.submit(() -> {
                try {
                    tx.executeWithoutResult(s -> scripts.approve(project, new ReviewDecisionRequest("ok"), reviewer2.getId()));
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            });
            Thread.sleep(700);
            assertThat(second.isDone()).as("the second decision waits on the project row").isFalse();
            release.countDown();
            first.get(10, TimeUnit.SECONDS);
            assertThat(second.get(10, TimeUnit.SECONDS)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getMessage()).contains("CHANGE_REQUESTED"));
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
        assertThat(projects.findById(project).orElseThrow().getScriptStatus()).isEqualTo(ScriptStatus.CHANGE_REQUESTED);
        assertThat(decisions(project)).isEqualTo(1);
    }

    @Test
    @DisplayName("BR-NEW-C: two clip approvals at once trigger one render, not two")
    void concurrentVideoApprovalsRenderOnce() throws Exception {
        String project = clipInReview();
        List<Throwable> outcomes = race(
            () -> { feedback.approveVideo(project, reviewer1.getId(), "ok"); return null; },
            () -> { feedback.approveVideo(project, reviewer2.getId(), "ok"); return null; });

        assertThat(outcomes).filteredOn(t -> t == null).hasSize(1);
        verify(render, times(1)).renderApproved(anyString(), anyString());
        assertThat(decisions(project)).isEqualTo(1);
    }

    @Test
    @DisplayName("BR-NEW-C: approve-video and send-back at once run one after the other; each reads the state the other left")
    void approveVideoAndSendBackAtOnce() throws Exception {
        String project = clipInReview();
        List<Throwable> outcomes = race(
            () -> { feedback.approveVideo(project, reviewer1.getId(), "ok"); return null; },
            () -> { feedback.sendBackToProduction(project, reviewer2.getId(), "sửa"); return null; });
        // The send-back always applies: from IN_QA, or from APPROVED (the clip is not published).
        assertThat(outcomes.get(1)).isNull();
        // The approval applies only if it ran first; after a send-back it reads NOT_RENDERED and is refused.
        int expected = outcomes.get(0) == null ? 2 : 1;
        assertThat(decisions(project)).isEqualTo(expected);
        assertThat(projects.findById(project).orElseThrow().getVideoStatus()).isEqualTo(VideoStatus.NOT_RENDERED);
        if (outcomes.get(0) != null) {
            assertThat(outcomes.get(0)).isInstanceOf(com.stemotion.core.exception.ApiException.class)
                .hasMessageContaining("only a clip in QA can be approved");
        }
    }

    @Test
    @DisplayName("BR-NEW-C: a request that cannot get the project row within the lock timeout fails instead of hanging")
    void lockTimeoutEndsTheWait() throws Exception {
        String project = submittedScript();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<?> holder = pool.submit(() -> tx.executeWithoutResult(s -> {
                scripts.lockOrThrow(project);
                locked.countDown();
                await(release);
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            ReflectionTestUtils.setField(scripts, "projectLockTimeout", "300ms");
            long started = System.nanoTime();
            assertThatThrownBy(() -> tx.executeWithoutResult(s ->
                scripts.approve(project, new ReviewDecisionRequest("ok"), reviewer1.getId())))
                .isInstanceOf(PessimisticLockingFailureException.class);
            assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isLessThan(5_000);
            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
        assertThat(decisions(project)).isZero();
    }

    // ------------------------------------------------------------------ fixtures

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

    private String submittedScript() {
        String project = draftScript();
        tx.executeWithoutResult(s -> scripts.submitForReview(project, writer.getId()));
        return project;
    }

    private String clipInReview() {
        String project = draftScript();
        jdbc.update("update clip_projects set script_status = 'APPROVED' where id = ?", project);
        jdbc.update("update script_versions set status = 'APPROVED' where project_id = ?", project);
        tx.executeWithoutResult(s -> feedback.submitForVideoReview(project, producer.getId()));
        return project;
    }

    private int decisions(String project) {
        return jdbc.queryForObject("select count(*) from status_histories where project_id = ? and event_type = 'REVIEW_DECISION'",
            Integer.class, project);
    }

    private void setRole(User user, String role) {
        jdbc.update("update workspace_members set role = ? where user_id = ? and workspace_id = ?", role, user.getId(), ws.getId());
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

    /** Runs both calls at the same moment, each in its own transaction; returns what each threw (or null). */
    private List<Throwable> race(Callable<?> first, Callable<?> second) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Throwable>> results = new ArrayList<>();
            for (Callable<?> call : List.of(first, second)) {
                results.add(pool.submit(() -> {
                    start.await();
                    try {
                        tx.execute(status -> {
                            try { return call.call(); } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new RuntimeException(e); }
                        });
                        return null;
                    } catch (Throwable t) {
                        return t;
                    }
                }));
            }
            start.countDown();
            List<Throwable> outcomes = new ArrayList<>();
            for (Future<Throwable> result : results) outcomes.add(result.get(30, TimeUnit.SECONDS));
            return outcomes;
        } finally {
            pool.shutdownNow();
        }
    }

    private static void assertCode(Runnable call, int status, String code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getStatus().value()).isEqualTo(status);
            if (code != null) assertThat(ex.getCode()).isEqualTo(code);
        });
    }
}
