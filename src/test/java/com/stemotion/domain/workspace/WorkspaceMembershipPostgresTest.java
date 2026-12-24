package com.stemotion.domain.workspace;

import com.stemotion.core.enums.StemEnums.WorkspaceStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.entity.GoogleWhitelist;
import com.stemotion.domain.auth.entity.SystemRole;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.repository.GoogleWhitelistRepository;
import com.stemotion.domain.auth.repository.UserRepository;
import com.stemotion.domain.auth.service.GoogleWhitelistService;
import com.stemotion.domain.notification.NotificationService;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberByLoginRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberResult;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.ChangeWorkspaceStatusRequest;
import com.stemotion.domain.workspace.entity.Workspace;
import com.stemotion.domain.workspace.entity.WorkspaceMember;
import com.stemotion.domain.workspace.entity.WorkspaceRole;
import com.stemotion.domain.workspace.repository.WorkspaceMemberRepository;
import com.stemotion.domain.workspace.repository.WorkspaceRepository;
import com.stemotion.domain.workspace.service.WorkspaceMembershipService;
import com.stemotion.domain.workspace.service.WorkspaceService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Defense round 2, package 6: the Leader brings people into the workspace without an administrator. */
@DataJpaTest(properties = {"spring.flyway.enabled=true", "spring.flyway.locations=classpath:db/migration,classpath:db/auth-v2-e2e",
    "spring.jpa.hibernate.ddl-auto=validate"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({WorkspaceMembershipService.class, WorkspaceService.class, GoogleWhitelistService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class WorkspaceMembershipPostgresTest {
    static EmbeddedPostgres postgres;

    @TestConfiguration static class Config {
        @Bean DataSource dataSource() throws Exception {
            postgres = EmbeddedPostgres.builder().start();
            return postgres.getDatabase("postgres", "postgres", Map.of("stringtype", "unspecified"));
        }
    }

    @AfterAll static void close() throws Exception { if (postgres != null) postgres.close(); }

    @MockBean NotificationService emails;

    @Autowired WorkspaceMembershipService membership;
    @Autowired WorkspaceService workspaces;
    @Autowired WorkspaceRepository workspaceRows;
    @Autowired WorkspaceMemberRepository seats;
    @Autowired UserRepository users;
    @Autowired GoogleWhitelistRepository whitelist;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;

    private User leader;
    private Workspace ws;

    @BeforeEach void aWorkspaceWithItsLeader() {
        leader = user("leader." + shortId(), SystemRole.USER, User.UserStatus.ACTIVE);
        ws = workspaceRows.save(Workspace.builder().name("Tổ KHTN").createdBy(leader).build());
        seats.save(WorkspaceMember.builder().workspace(ws).user(leader).role(WorkspaceRole.WRITER).isLeader(true).build());
    }

    private static String shortId() { return UUID.randomUUID().toString().substring(0, 8); }

    private static String gmail(String name) { return name + "." + shortId() + "@gmail.com"; }

    private User user(String username, SystemRole role, User.UserStatus status) {
        return users.save(User.builder().fullName("Người dùng " + username).username(username).passwordHash("hash")
            .email(username.contains("@") ? username : null)
            .systemRole(role).status(status).build());
    }

    private GoogleWhitelist grant(String email, String status) {
        GoogleWhitelist w = new GoogleWhitelist();
        w.setEmail(email); w.setStatus(status); w.setCreatedBy("seed"); w.setUpdatedBy("seed");
        if ("REVOKED".equals(status)) w.setRevokedAt(LocalDateTime.now());
        return whitelist.saveAndFlush(w);
    }

    private void link(User user, GoogleWhitelist w) {
        jdbc.update("insert into google_identities(id,user_id,whitelist_id,google_subject,email,linked_at,created_at,updated_at) "
            + "values (?::uuid,?,?::uuid,?,?,now(),now(),now())",
            UUID.randomUUID().toString(), user.getId(), w.getId(), "sub-" + w.getId(), w.getEmail());
    }

    private AddMemberResult add(String login, WorkspaceRole role) {
        return membership.add(ws.getId(), new AddMemberByLoginRequest(login, role), leader.getId());
    }

    private void signIn(User user, String email) {
        tx.executeWithoutResult(t -> membership.seatOnSignIn(users.findById(user.getId()).orElseThrow(), email));
    }

    private static void refused(ThrowingCallable call, int status, String message) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(status))
            .hasMessageContaining(message);
    }

    @Test void aGmailWithoutAnAccountMaySignInAndIsSeatedByItsFirstSignIn() {
        String email = gmail("binh");
        AddMemberResult added = add("  " + email.toUpperCase() + " ", WorkspaceRole.REVIEWER);

        assertThat(added.member()).isNull();
        assertThat(added.pending().email()).isEqualTo(email);
        GoogleWhitelist grant = whitelist.findByEmail(email).orElseThrow();
        assertThat(grant.isActive()).isTrue();
        assertThat(grant.getCreatedBy()).isEqualTo(leader.getId());
        verify(emails).enqueue(any());
        assertThat(membership.waitingFor(ws.getId())).singleElement()
            .satisfies(w -> { assertThat(w.role()).isEqualTo(WorkspaceRole.REVIEWER); assertThat(w.revoked()).isFalse(); });

        User binh = user("binh." + shortId(), SystemRole.USER, User.UserStatus.ACTIVE);
        signIn(binh, email);
        assertThat(membership.waitingFor(ws.getId())).isEmpty();
        assertThat(seats.findByWorkspaceIdAndUserId(ws.getId(), binh.getId())).hasValueSatisfying(seat -> {
            assertThat(seat.getRole()).isEqualTo(WorkspaceRole.REVIEWER);
            assertThat(seat.isLeader()).isFalse();
        });
        // Signing in again changes nothing.
        signIn(binh, email);
        assertThat(workspaces.findMembers(ws.getId())).hasSize(2);
    }

    @Test void someoneWithAnAccountIsSeatedAtOnceByGmailOrByAccountName() {
        String email = gmail("chau");
        User chau = user("chau." + shortId(), SystemRole.USER, User.UserStatus.ACTIVE);
        link(chau, grant(email, "ACTIVE"));
        assertThat(add(email, WorkspaceRole.PRODUCER).member().userId()).isEqualTo(chau.getId());

        User dung = user("dung." + shortId(), SystemRole.USER, User.UserStatus.ACTIVE);
        assertThat(add(dung.getUsername().toUpperCase(), WorkspaceRole.REVIEWER).member().userId()).isEqualTo(dung.getId());
        // A migrated account that signs in with its email as the account name is found by it.
        User migrated = user("old." + shortId() + "@fpt.edu.vn", SystemRole.USER, User.UserStatus.ACTIVE);
        assertThat(add(migrated.getUsername(), WorkspaceRole.WRITER).member().userId()).isEqualTo(migrated.getId());

        assertThat(membership.waitingFor(ws.getId())).isEmpty();
        verify(emails, never()).enqueue(any());
        refused(() -> add(email, WorkspaceRole.PRODUCER), 409, "already a member");
    }

    @Test void whoCannotJoinIsRefusedWithTheReason() {
        String revoked = gmail("revoked");
        grant(revoked, "REVOKED");
        refused(() -> add(revoked, WorkspaceRole.WRITER), 409, "thu hồi quyền đăng nhập");
        refused(() -> add(user("locked." + shortId(), SystemRole.USER, User.UserStatus.INACTIVE).getUsername(), WorkspaceRole.WRITER), 409, "đang bị khóa");
        refused(() -> add(user("admin." + shortId(), SystemRole.ADMIN, User.UserStatus.ACTIVE).getUsername(), WorkspaceRole.WRITER), 409, "quản trị hệ thống");
        refused(() -> add("khong.co.ai", WorkspaceRole.WRITER), 404, "hãy nhập Gmail");
        refused(() -> add("lan@truong.edu.vn", WorkspaceRole.WRITER), 400, "@gmail.com");
        assertThat(workspaces.findMembers(ws.getId())).hasSize(1);
        assertThat(membership.waitingFor(ws.getId())).isEmpty();
    }

    @Test void aGmailWaitsOnceAndTheListIsBounded() {
        String email = gmail("one");
        add(email, WorkspaceRole.WRITER);
        refused(() -> add(email, WorkspaceRole.PRODUCER), 409, "đang chờ đăng nhập lần đầu");
        for (int i = 1; i < 15; i++) add(gmail("p" + i), WorkspaceRole.WRITER);
        String extra = gmail("extra");
        refused(() -> add(extra, WorkspaceRole.WRITER), 409, "15 người chờ");
        assertThat(whitelist.findByEmail(extra)).isEmpty();
        verify(emails, times(15)).enqueue(any());
    }

    @Test void theLeaderCancelsAWaitingSeatOfTheirOwnWorkspaceOnly() {
        String email = gmail("cancel");
        String id = add(email, WorkspaceRole.WRITER).pending().id();
        Workspace other = workspaceRows.save(Workspace.builder().name("Tổ khác").createdBy(leader).build());
        refused(() -> membership.cancelWaiting(other.getId(), id, leader.getId()), 404, "không còn trong danh sách chờ");
        membership.cancelWaiting(ws.getId(), id, leader.getId());
        assertThat(membership.waitingFor(ws.getId())).isEmpty();

        User late = user("late." + shortId(), SystemRole.USER, User.UserStatus.ACTIVE);
        signIn(late, email);
        assertThat(seats.findByWorkspaceIdAndUserId(ws.getId(), late.getId())).isEmpty();
    }

    @Test void anArchivedWorkspaceKeepsTheSeatWaitingAndNeverBlocksTheSignIn() {
        String email = gmail("archived");
        add(email, WorkspaceRole.WRITER);
        workspaces.changeStatus(ws.getId(), new ChangeWorkspaceStatusRequest(WorkspaceStatus.ARCHIVED, "Đóng tổ"), leader.getId());
        refused(() -> add(gmail("later"), WorkspaceRole.WRITER), 409, "read");

        User person = user("person." + shortId(), SystemRole.USER, User.UserStatus.ACTIVE);
        signIn(person, email);
        assertThat(membership.waitingFor(ws.getId())).hasSize(1);
        workspaces.changeStatus(ws.getId(), new ChangeWorkspaceStatusRequest(WorkspaceStatus.ACTIVE, "Mở lại"), leader.getId());
        signIn(person, email);
        assertThat(seats.findByWorkspaceIdAndUserId(ws.getId(), person.getId())).isPresent();
    }

    @Test void aRevokedGmailIsShownAsSuchInTheWaitingList() {
        String email = gmail("withdrawn");
        add(email, WorkspaceRole.WRITER);
        jdbc.update("update google_login_whitelist set status='REVOKED', revoked_at=now() where email=?", email);
        assertThat(membership.waitingFor(ws.getId())).singleElement().satisfies(w -> assertThat(w.revoked()).isTrue());
    }
}
