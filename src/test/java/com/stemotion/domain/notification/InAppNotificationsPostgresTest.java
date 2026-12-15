package com.stemotion.domain.notification;

import com.stemotion.core.enums.StemEnums.MemberStatus;
import com.stemotion.core.enums.StemEnums.ScriptStatus;
import com.stemotion.core.enums.StemEnums.StemSubject;
import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.domain.auth.entity.SystemRole;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.repository.UserRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.workspace.entity.Workspace;
import com.stemotion.domain.workspace.entity.WorkspaceMember;
import com.stemotion.domain.workspace.entity.WorkspaceRole;
import com.stemotion.domain.workspace.repository.WorkspaceMemberRepository;
import com.stemotion.domain.workspace.repository.WorkspaceRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {"spring.flyway.enabled=true", "spring.flyway.locations=classpath:db/migration,classpath:db/auth-v2-e2e",
    "spring.jpa.hibernate.ddl-auto=validate"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(InAppNotificationService.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class InAppNotificationsPostgresTest {
    static EmbeddedPostgres postgres;

    @TestConfiguration static class Config {
        @Bean DataSource dataSource() throws Exception {
            postgres = EmbeddedPostgres.builder().start();
            return postgres.getDatabase("postgres", "postgres", Map.of("stringtype", "unspecified"));
        }
    }

    @AfterAll static void close() throws Exception { if (postgres != null) postgres.close(); }

    @Autowired InAppNotificationService notifications;
    @Autowired UserRepository users;
    @Autowired WorkspaceRepository workspaces;
    @Autowired WorkspaceMemberRepository seats;
    @Autowired ClipProjectRepository projects;
    @Autowired com.stemotion.domain.collab.repository.ProjectMemberRepository projectMembers;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager;

    User writer, reviewer, producer, leftReviewer;
    ClipProject project;

    @BeforeEach void seed() {
        jdbc.update("delete from app_notifications");
        User admin = user("admin", SystemRole.ADMIN);
        writer = user("writer", SystemRole.USER);
        reviewer = user("reviewer", SystemRole.USER);
        producer = user("producer", SystemRole.USER);
        leftReviewer = user("left", SystemRole.USER);
        Workspace ws = workspaces.save(Workspace.builder().name("Notify " + UUID.randomUUID()).createdBy(admin).build());
        seat(ws, writer, WorkspaceRole.WRITER, MemberStatus.ACTIVE);
        seat(ws, reviewer, WorkspaceRole.REVIEWER, MemberStatus.ACTIVE);
        seat(ws, producer, WorkspaceRole.PRODUCER, MemberStatus.ACTIVE);
        seat(ws, leftReviewer, WorkspaceRole.REVIEWER, MemberStatus.INACTIVE);
        project = projects.save(ClipProject.builder().title("Định luật Ôm").subject(StemSubject.Physics)
            .owner(writer).workspace(ws).scriptStatus(ScriptStatus.IN_REVIEW).videoStatus(VideoStatus.NOT_RENDERED).build());
    }

    @Test void aNoticeReachesActiveMembersWithTheTargetRoleButNotTheActor() {
        notifications.deliver(new InAppNotice(project.getId(), writer.getId(), "SCRIPT_SUBMITTED",
            "Kịch bản cần duyệt", "Writer đã gửi duyệt", Set.of(WorkspaceRole.REVIEWER, WorkspaceRole.WRITER)));

        assertThat(notifications.inbox(reviewer.getId()).unread()).isEqualTo(1);
        assertThat(notifications.inbox(reviewer.getId()).items().get(0).title()).isEqualTo("Kịch bản cần duyệt");
        assertThat(notifications.inbox(reviewer.getId()).items().get(0).projectId()).isEqualTo(project.getId());
        assertThat(notifications.inbox(writer.getId()).items()).as("the actor").isEmpty();
        assertThat(notifications.inbox(producer.getId()).items()).as("other role").isEmpty();
        assertThat(notifications.inbox(leftReviewer.getId()).items()).as("revoked seat").isEmpty();
    }

    @Test void anEmptyRoleSetReachesEveryActiveMember() {
        notifications.deliver(new InAppNotice(project.getId(), null, "VIDEO_PUBLISHED", "Đã đăng", null, Set.of()));
        assertThat(jdbc.queryForObject("select count(*) from app_notifications", Integer.class)).isEqualTo(3);
    }

    @Test void aProjectWithProjectRolesReachesOnlyItsActiveProjectMembers() {
        projectMembers.save(com.stemotion.domain.collab.entity.ProjectMember.builder().projectId(project.getId())
            .userId(producer.getId()).role(WorkspaceRole.REVIEWER).build());
        projectMembers.save(com.stemotion.domain.collab.entity.ProjectMember.builder().projectId(project.getId())
            .userId(writer.getId()).role(WorkspaceRole.REVIEWER)
            .status(com.stemotion.domain.collab.entity.CollabEnums.MemberStatus.REVOKED).build());

        notifications.deliver(new InAppNotice(project.getId(), null, "SCRIPT_SUBMITTED", "Chờ duyệt", null,
            Set.of(WorkspaceRole.REVIEWER)));

        assertThat(notifications.inbox(producer.getId()).unread()).as("project reviewer").isEqualTo(1);
        assertThat(notifications.inbox(reviewer.getId()).items()).as("workspace reviewer outside the project").isEmpty();
        assertThat(notifications.inbox(writer.getId()).items()).as("revoked project member").isEmpty();
    }

    @Test void aUserMarksOnlyTheirOwnNoticesRead() {
        notifications.deliver(new InAppNotice(project.getId(), null, "VIDEO_PUBLISHED", "Đã đăng", null, Set.of()));
        String reviewersNotice = notifications.inbox(reviewer.getId()).items().get(0).id();

        notifications.markRead(reviewersNotice, producer.getId());
        assertThat(notifications.inbox(reviewer.getId()).unread()).as("someone else's id changes nothing").isEqualTo(1);

        notifications.markRead(reviewersNotice, reviewer.getId());
        assertThat(notifications.inbox(reviewer.getId()).unread()).isZero();
        assertThat(notifications.inbox(reviewer.getId()).items().get(0).read()).isTrue();

        notifications.markAllRead(producer.getId());
        assertThat(notifications.inbox(producer.getId()).unread()).isZero();
        assertThat(notifications.inbox(writer.getId()).unread()).isEqualTo(1);
    }

    @Test void aNoticeIsWrittenOnlyAfterTheChangeCommits() {
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            notifications.announce(new InAppNotice(project.getId(), null, "VIDEO_PUBLISHED", "Đã đăng", null, Set.of()));
            tx.setRollbackOnly();
        });
        assertThat(jdbc.queryForObject("select count(*) from app_notifications", Integer.class)).as("rolled back").isZero();

        new TransactionTemplate(manager).executeWithoutResult(tx ->
            notifications.announce(new InAppNotice(project.getId(), null, "VIDEO_PUBLISHED", "Đã đăng", null, Set.of())));
        assertThat(jdbc.queryForObject("select count(*) from app_notifications", Integer.class)).isEqualTo(3);
    }

    @Test void aMissingTableNeverBreaksTheChangeThatAnnouncedIt() {
        jdbc.execute("alter table app_notifications rename to app_notifications_away");
        try {
            new TransactionTemplate(manager).executeWithoutResult(tx -> {
                jdbc.update("update clip_projects set title='Đã đổi' where id=?", project.getId());
                notifications.announce(new InAppNotice(project.getId(), null, "VIDEO_PUBLISHED", "Đã đăng", null, Set.of()));
            });
            assertThat(jdbc.queryForObject("select title from clip_projects where id=?", String.class, project.getId()))
                .isEqualTo("Đã đổi");
        } finally {
            jdbc.execute("alter table app_notifications_away rename to app_notifications");
        }
    }

    @Test void administratorsHearAboutApplications() {
        User activeAdmin = user("admin-on", SystemRole.ADMIN);
        User inactiveAdmin = users.save(User.builder().fullName("admin-off").email("off-" + UUID.randomUUID() + "@test.invalid")
            .systemRole(SystemRole.ADMIN).status(User.UserStatus.INACTIVE).build());

        notifications.announceToAdministrators("WORKSPACE_APPLICATION_SUBMITTED", "Đơn đăng ký workspace mới", "3 người");

        var inbox = notifications.inbox(activeAdmin.getId());
        assertThat(inbox.unread()).isEqualTo(1);
        assertThat(inbox.items().get(0).type()).isEqualTo("WORKSPACE_APPLICATION_SUBMITTED");
        assertThat(inbox.items().get(0).projectId()).isNull();
        assertThat(notifications.inbox(inactiveAdmin.getId()).items()).as("inactive administrator").isEmpty();
        assertThat(notifications.inbox(writer.getId()).items()).as("not an administrator").isEmpty();
    }

    private User user(String name, SystemRole role) {
        return users.save(User.builder().fullName(name).email(name + "-" + UUID.randomUUID() + "@test.invalid")
            .systemRole(role).status(User.UserStatus.ACTIVE).build());
    }

    private void seat(Workspace ws, User user, WorkspaceRole role, MemberStatus status) {
        seats.save(WorkspaceMember.builder().workspace(ws).user(user).role(role).isLeader(false).status(status).build());
    }
}
