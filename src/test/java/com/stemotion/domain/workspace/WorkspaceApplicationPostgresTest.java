package com.stemotion.domain.workspace;

import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.repository.GoogleWhitelistRepository;
import com.stemotion.domain.auth.service.GoogleWhitelistService;
import com.stemotion.domain.notification.InAppNotificationService;
import com.stemotion.domain.notification.NotificationService;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.ApplicantMember;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.RejectApplication;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.SubmitApplication;
import com.stemotion.domain.workspace.entity.WorkspaceApplication;
import com.stemotion.domain.workspace.entity.WorkspaceRole;
import com.stemotion.domain.workspace.repository.WorkspaceApplicationRepository;
import com.stemotion.domain.workspace.service.WorkspaceApplicationService;
import com.stemotion.domain.workspace.service.WorkspaceMembershipService;
import com.stemotion.domain.workspace.service.WorkspaceService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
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
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@DataJpaTest(properties = {"spring.flyway.enabled=true", "spring.flyway.locations=classpath:db/migration,classpath:db/auth-v2-e2e",
    "spring.jpa.hibernate.ddl-auto=validate"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({WorkspaceApplicationService.class, GoogleWhitelistService.class, WorkspaceMembershipService.class, WorkspaceService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class WorkspaceApplicationPostgresTest {
    static EmbeddedPostgres postgres;

    @TestConfiguration static class Config {
        @Bean DataSource dataSource() throws Exception {
            postgres = EmbeddedPostgres.builder().start();
            return postgres.getDatabase("postgres", "postgres", Map.of("stringtype", "unspecified"));
        }
    }

    @AfterAll static void close() throws Exception { if (postgres != null) postgres.close(); }

    @MockBean NotificationService emails;
    @MockBean InAppNotificationService notices;

    @Autowired WorkspaceApplicationService service;
    @Autowired WorkspaceApplicationRepository applications;
    @Autowired GoogleWhitelistRepository whitelist;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void clean() {
        jdbc.update("delete from workspace_application_members");
        jdbc.update("delete from workspace_applications");
        jdbc.update("delete from workspace_pending_members");
        jdbc.update("delete from workspace_members");
        jdbc.update("delete from workspaces");
        jdbc.update("delete from google_identities");
        jdbc.update("delete from google_login_whitelist");
    }

    @Autowired com.stemotion.domain.auth.repository.UserRepository users;
    @Autowired WorkspaceService workspaceService;
    @Autowired WorkspaceMembershipService membership;
    @Autowired org.springframework.transaction.support.TransactionTemplate tx;

    private String admin;

    @BeforeEach void administrator() {
        admin = users.save(com.stemotion.domain.auth.entity.User.builder().fullName("Quản trị")
            .email(java.util.UUID.randomUUID() + "@test.invalid")
            .systemRole(com.stemotion.domain.auth.entity.SystemRole.ADMIN)
            .status(com.stemotion.domain.auth.entity.User.UserStatus.ACTIVE).build()).getId();
    }

    /** What a first Google sign-in does: an account linked to the Gmail, then the seats kept for it. */
    String firstSignIn(String email) {
        String userId = signedIn(whitelist.findByEmail(email).orElseThrow());
        tx.executeWithoutResult(t -> membership.seatOnSignIn(users.findById(userId).orElseThrow(), email));
        return userId;
    }

    String pending() {
        service.submit(application("lan.nguyen@gmail.com", reviewerAndProducer()));
        return applications.findAllByOrderByCreatedAtDesc().get(0).getId();
    }

    long version(String id) { return service.detail(id).version(); }

    com.stemotion.domain.auth.entity.GoogleWhitelist whitelisted(String email, String status) {
        var w = new com.stemotion.domain.auth.entity.GoogleWhitelist();
        w.setEmail(email); w.setStatus(status); w.setCreatedBy("seed"); w.setUpdatedBy("seed");
        if ("REVOKED".equals(status)) w.setRevokedAt(java.time.LocalDateTime.now());
        return whitelist.saveAndFlush(w);
    }

    String signedIn(com.stemotion.domain.auth.entity.GoogleWhitelist w) {
        return signedIn(w, com.stemotion.domain.auth.entity.SystemRole.USER, com.stemotion.domain.auth.entity.User.UserStatus.ACTIVE);
    }

    String signedIn(com.stemotion.domain.auth.entity.GoogleWhitelist w, com.stemotion.domain.auth.entity.SystemRole role,
                    com.stemotion.domain.auth.entity.User.UserStatus userStatus) {
        var user = users.save(com.stemotion.domain.auth.entity.User.builder().fullName("Đã đăng nhập")
            .email(java.util.UUID.randomUUID() + "@test.invalid")
            .systemRole(role).status(userStatus).build());
        jdbc.update("insert into google_identities(id,user_id,whitelist_id,google_subject,email,linked_at,created_at,updated_at) "
            + "values (?::uuid,?,?::uuid,?,?,now(),now(),now())",
            java.util.UUID.randomUUID().toString(), user.getId(), w.getId(), "sub-" + w.getId(), w.getEmail());
        return user.getId();
    }

    static SubmitApplication application(String contactEmail, List<ApplicantMember> members) {
        return new SubmitApplication("THPT Nguyễn Du", "Tổ KHTN", "Nguyễn Thị Lan", contactEmail, "0901 234 567",
            WorkspaceRole.WRITER, "Làm video bài giảng Vật lí 9", members, null);
    }

    static List<ApplicantMember> reviewerAndProducer() {
        return List.of(new ApplicantMember("Trần Văn Bình", "binh.tran@gmail.com", WorkspaceRole.REVIEWER),
            new ApplicantMember("Lê Minh Châu", "chau.le@gmail.com", WorkspaceRole.PRODUCER));
    }

    static int status(ApiException e) { return e.getStatus().value(); }

    @Test void submitStoresNormalisedApplicationAsPending() {
        service.submit(application("  Lan.Nguyen@Gmail.com ", reviewerAndProducer()));

        List<WorkspaceApplication> stored = applications.findAllByOrderByCreatedAtDesc();
        assertThat(stored).hasSize(1);
        WorkspaceApplication app = stored.get(0);
        assertThat(app.getStatus()).isEqualTo(WorkspaceApplication.Status.PENDING);
        assertThat(app.getContactEmail()).isEqualTo("lan.nguyen@gmail.com");
        Integer people = jdbc.queryForObject("select count(*) from workspace_application_members where application_id=?::uuid",
            Integer.class, app.getId());
        assertThat(people).isEqualTo(3);
        Map<String, Object> first = jdbc.queryForMap(
            "select email, contact, role from workspace_application_members where application_id=?::uuid order by position limit 1", app.getId());
        assertThat(first).containsEntry("email", "lan.nguyen@gmail.com").containsEntry("contact", true).containsEntry("role", "WRITER");
    }

    @Test void submitRefusesTeamWithoutProducer() {
        var members = List.of(new ApplicantMember("Trần Văn Bình", "binh.tran@gmail.com", WorkspaceRole.REVIEWER),
            new ApplicantMember("Lê Minh Châu", "chau.le@gmail.com", WorkspaceRole.REVIEWER));
        assertThatThrownBy(() -> service.submit(application("lan.nguyen@gmail.com", members)))
            .isInstanceOfSatisfying(ApiException.class, e -> {
                assertThat(status(e)).isEqualTo(400);
                assertThat(e.getMessage()).contains("Sản xuất");
            });
        assertThat(applications.count()).isZero();
    }

    @Test void submitRefusesDuplicateEmailIgnoringCase() {
        var members = List.of(new ApplicantMember("Trần Văn Bình", "LAN.NGUYEN@gmail.com", WorkspaceRole.REVIEWER),
            new ApplicantMember("Lê Minh Châu", "chau.le@gmail.com", WorkspaceRole.PRODUCER));
        assertThatThrownBy(() -> service.submit(application("lan.nguyen@gmail.com", members)))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(400));
        assertThat(applications.count()).isZero();
    }

    @Test void submitRefusesNonGmail() {
        assertThatThrownBy(() -> service.submit(application("lan@thpt.edu.vn", reviewerAndProducer())))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(400));
        assertThat(applications.count()).isZero();
    }

    @Test void submitRefusesSecondPendingForSameContact() {
        service.submit(application("lan.nguyen@gmail.com", reviewerAndProducer()));
        assertThatThrownBy(() -> service.submit(application("Lan.Nguyen@gmail.com", reviewerAndProducer())))
            .isInstanceOfSatisfying(ApiException.class, e -> {
                assertThat(status(e)).isEqualTo(409);
                assertThat(e.getMessage()).isEqualTo("Đã có một đơn đang chờ duyệt cho email này.");
            });
        assertThat(applications.count()).isEqualTo(1);
    }

    @Test void submitWithHoneypotStoresNothing() {
        var base = application("lan.nguyen@gmail.com", reviewerAndProducer());
        var bot = new SubmitApplication(base.organizationName(), base.teamName(), base.contactName(), base.contactEmail(),
            base.contactPhone(), base.contactRole(), base.purpose(), base.members(), "https://spam.example");
        assertThat(service.submit(bot)).isFalse();
        assertThat(applications.count()).isZero();
        assertThat(service.submit(base)).isTrue();
    }

    @Test void submitKeepsVietnameseNamesAtMaxLength() {
        String longName = "Ễ".repeat(120);
        var members = List.of(new ApplicantMember(longName, "binh.tran@gmail.com", WorkspaceRole.REVIEWER),
            new ApplicantMember("Lê Minh Châu", "chau.le@gmail.com", WorkspaceRole.PRODUCER));
        service.submit(application("lan.nguyen@gmail.com", members));
        String stored = jdbc.queryForObject("select full_name from workspace_application_members where email='binh.tran@gmail.com'", String.class);
        assertThat(stored).isEqualTo(longName);
    }

    @Test void submitAnnouncesToAdministrators() {
        service.submit(application("lan.nguyen@gmail.com", reviewerAndProducer()));
        verify(notices).announceToAdministrators(eq("WORKSPACE_APPLICATION_SUBMITTED"), anyString(), anyString());
    }

    @Test void listFiltersByStatusNewestFirst() {
        service.submit(application("lan.nguyen@gmail.com", reviewerAndProducer()));
        service.submit(application("hoa.pham@gmail.com", List.of(
            new ApplicantMember("Đỗ Thu Hà", "ha.do@gmail.com", WorkspaceRole.REVIEWER),
            new ApplicantMember("Vũ Quang Huy", "huy.vu@gmail.com", WorkspaceRole.PRODUCER))));
        jdbc.update("update workspace_applications set status='REJECTED' where contact_email='lan.nguyen@gmail.com'");

        var all = service.list(null);
        assertThat(all).extracting(s -> s.contactEmail()).containsExactly("hoa.pham@gmail.com", "lan.nguyen@gmail.com");
        assertThat(all.get(0).people()).isEqualTo(3);
        assertThat(service.list(WorkspaceApplication.Status.PENDING)).extracting(s -> s.contactEmail())
            .containsExactly("hoa.pham@gmail.com");
    }

    @Test void approveOpensTheWorkspaceAndKeepsASeatForEveryGmail() {
        String id = pending();
        var detail = service.approve(id, version(id), admin);

        assertThat(detail.status()).isEqualTo(WorkspaceApplication.Status.WORKSPACE_CREATED);
        assertThat(workspaceService.findById(detail.workspaceId()).name()).isEqualTo("THPT Nguyễn Du · Tổ KHTN");
        assertThat(workspaceService.findMembers(detail.workspaceId())).isEmpty();
        assertThat(membership.waitingFor(detail.workspaceId()))
            .extracting(w -> w.fullName() + "/" + w.email() + "/" + w.role() + "/" + w.isLeader())
            .containsExactlyInAnyOrder("Nguyễn Thị Lan/lan.nguyen@gmail.com/WRITER/true",
                "Trần Văn Bình/binh.tran@gmail.com/REVIEWER/false", "Lê Minh Châu/chau.le@gmail.com/PRODUCER/false");
        assertThat(detail.reviewedBy()).isEqualTo(admin);
        assertThat(detail.reviewedAt()).isNotNull();
        for (String email : List.of("lan.nguyen@gmail.com", "binh.tran@gmail.com", "chau.le@gmail.com")) {
            var w = whitelist.findByEmail(email);
            assertThat(w).as(email).isPresent();
            assertThat(w.get().isActive()).isTrue();
            assertThat(w.get().getCreatedBy()).isEqualTo(admin);
        }
        assertThat(detail.members()).allSatisfy(m -> {
            assertThat(m.whitelist()).isEqualTo("ACTIVE");
            assertThat(m.userId()).isNull();
        });
    }

    /** Nobody comes back to the application: each person's first sign-in seats them, in any order. */
    @Test void everyoneIsSeatedByTheirFirstSignInAndTheContactLeads() {
        String id = pending();
        String ws = service.approve(id, version(id), admin).workspaceId();
        String binh = firstSignIn("binh.tran@gmail.com");
        assertThat(workspaceService.findMembers(ws)).singleElement().satisfies(m -> {
            assertThat(m.userId()).isEqualTo(binh);
            assertThat(m.isLeader()).isFalse();
        });
        String lan = firstSignIn("lan.nguyen@gmail.com");
        firstSignIn("chau.le@gmail.com");

        var members = workspaceService.findMembers(ws);
        assertThat(members).extracting(m -> m.role()).containsExactlyInAnyOrder(WorkspaceRole.WRITER, WorkspaceRole.REVIEWER, WorkspaceRole.PRODUCER);
        assertThat(members).filteredOn(m -> m.isLeader()).extracting(m -> m.userId()).containsExactly(lan);
        assertThat(membership.waitingFor(ws)).isEmpty();
    }

    /** The contact never came, the administrator appointed someone: a late contact joins as a member. */
    @Test void aLateContactDoesNotTakeTheDesignationBack() {
        String id = pending();
        String ws = service.approve(id, version(id), admin).workspaceId();
        String binh = firstSignIn("binh.tran@gmail.com");
        String seat = workspaceService.findMembers(ws).get(0).id();
        workspaceService.updateMember(ws, seat,
            new com.stemotion.domain.workspace.dto.WorkspaceDtos.UpdateMemberRequest(null, null, true), admin);
        firstSignIn("lan.nguyen@gmail.com");
        assertThat(workspaceService.findMembers(ws)).filteredOn(m -> m.isLeader()).extracting(m -> m.userId()).containsExactly(binh);
    }

    @Test void approveOpensAnApplicationAcceptedBeforeThisRule() {
        String id = pending();
        jdbc.update("update workspace_applications set status='APPROVED' where id=?::uuid", id);
        assertThat(service.approve(id, version(id), admin).status()).isEqualTo(WorkspaceApplication.Status.WORKSPACE_CREATED);
    }

    @Test void approveKeepsAlreadyActiveEmailAndSeatsItsUserAtOnce() {
        var existing = whitelisted("binh.tran@gmail.com", "ACTIVE");
        String userId = signedIn(existing);
        String id = pending();

        var detail = service.approve(id, version(id), admin);

        assertThat(whitelist.count()).isEqualTo(3);
        assertThat(whitelist.findByEmail("binh.tran@gmail.com").get().getCreatedBy()).isEqualTo("seed");
        var binh = detail.members().stream().filter(m -> m.email().equals("binh.tran@gmail.com")).findFirst().orElseThrow();
        assertThat(binh.whitelist()).isEqualTo("ACTIVE");
        assertThat(binh.userId()).isEqualTo(userId);
        assertThat(workspaceService.findMembers(detail.workspaceId())).extracting(m -> m.userId()).containsExactly(userId);
        assertThat(membership.waitingFor(detail.workspaceId())).extracting(w -> w.email())
            .containsExactlyInAnyOrder("lan.nguyen@gmail.com", "chau.le@gmail.com");
    }

    @Test void approveRefusesWhenAnEmailIsRevoked() {
        whitelisted("chau.le@gmail.com", "REVOKED");
        String id = pending();

        assertThatThrownBy(() -> service.approve(id, version(id), admin))
            .isInstanceOfSatisfying(ApiException.class, e -> {
                assertThat(status(e)).isEqualTo(409);
                assertThat(e.getMessage()).contains("chau.le@gmail.com");
            });
        assertThat(whitelist.count()).isEqualTo(1);
        assertThat(service.detail(id).status()).isEqualTo(WorkspaceApplication.Status.PENDING);
        assertThat(service.detail(id).members()).filteredOn(m -> m.email().equals("chau.le@gmail.com"))
            .extracting(m -> m.whitelist()).containsExactly("REVOKED");
    }

    @Test void approveRefusesALockedAccountAndAnAdministratorBeforeOpeningAnything() {
        signedIn(whitelisted("chau.le@gmail.com", "ACTIVE"), com.stemotion.domain.auth.entity.SystemRole.USER,
            com.stemotion.domain.auth.entity.User.UserStatus.INACTIVE);
        String id = pending();
        assertThatThrownBy(() -> service.approve(id, version(id), admin))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(409))
            .hasMessageContaining("đang bị khóa").hasMessageContaining("chau.le@gmail.com");
        jdbc.update("update users set status='ACTIVE', system_role='ADMIN' where id=(select user_id from google_identities where email='chau.le@gmail.com')");
        assertThatThrownBy(() -> service.approve(id, version(id), admin))
            .isInstanceOf(ApiException.class).hasMessageContaining("quản trị hệ thống");
        assertThat(jdbc.queryForObject("select count(*) from workspaces", Integer.class)).isZero();
        assertThat(service.detail(id).status()).isEqualTo(WorkspaceApplication.Status.PENDING);
    }

    @Test void aLongOrganisationNameStillFitsTheWorkspaceName() {
        var base = application("lan.nguyen@gmail.com", reviewerAndProducer());
        service.submit(new SubmitApplication("Ễ".repeat(200), "Ổ".repeat(120), base.contactName(), base.contactEmail(),
            base.contactPhone(), base.contactRole(), base.purpose(), base.members(), null));
        String id = applications.findAllByOrderByCreatedAtDesc().get(0).getId();
        String name = workspaceService.findById(service.approve(id, version(id), admin).workspaceId()).name();
        assertThat(name).hasSize(255).endsWith(" · " + "Ổ".repeat(120));
    }

    @Test void approveWithStaleVersionIsRefused() {
        String id = pending();
        long stale = version(id);
        service.approve(id, stale, admin);
        long before = whitelist.count();

        assertThatThrownBy(() -> service.approve(id, stale, "admin-2"))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(409));
        assertThat(whitelist.count()).isEqualTo(before);
        assertThat(service.detail(id).reviewedBy()).isEqualTo(admin);
    }

    @Test void approveOrRejectOnlyFromPending() {
        String id = pending();
        service.approve(id, version(id), admin);
        long now = version(id);
        assertThatThrownBy(() -> service.approve(id, now, admin))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(409));
        assertThatThrownBy(() -> service.reject(id, new RejectApplication(now, "Thiếu thông tin"), admin))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(409));
        assertThat(service.detail(id).status()).isEqualTo(WorkspaceApplication.Status.WORKSPACE_CREATED);
    }

    @Test void rejectStoresReason() {
        String id = pending();
        var detail = service.reject(id, new RejectApplication(version(id), "  Chưa xác minh được trường  "), admin);

        assertThat(detail.status()).isEqualTo(WorkspaceApplication.Status.REJECTED);
        assertThat(detail.rejectReason()).isEqualTo("Chưa xác minh được trường");
        assertThat(detail.reviewedBy()).isEqualTo(admin);
        assertThat(whitelist.count()).isZero();
    }

    @Test void detailOfUnknownApplicationIs404() {
        assertThatThrownBy(() -> service.detail(java.util.UUID.randomUUID().toString()))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(404));
    }

    @Test void detailSaysWhetherEachAccountCanJoinAWorkspace() {
        var lan = whitelisted("lan.nguyen@gmail.com", "ACTIVE");
        var binh = whitelisted("binh.tran@gmail.com", "ACTIVE");
        var chau = whitelisted("chau.le@gmail.com", "ACTIVE");
        signedIn(lan, com.stemotion.domain.auth.entity.SystemRole.USER, com.stemotion.domain.auth.entity.User.UserStatus.ACTIVE);
        signedIn(binh, com.stemotion.domain.auth.entity.SystemRole.USER, com.stemotion.domain.auth.entity.User.UserStatus.INACTIVE);
        signedIn(chau, com.stemotion.domain.auth.entity.SystemRole.ADMIN, com.stemotion.domain.auth.entity.User.UserStatus.ACTIVE);
        String id = pending();

        var accounts = service.detail(id).members().stream()
            .collect(java.util.stream.Collectors.toMap(m -> m.email(), m -> m.account()));
        assertThat(accounts).containsEntry("lan.nguyen@gmail.com", "READY")
            .containsEntry("binh.tran@gmail.com", "INACTIVE")
            .containsEntry("chau.le@gmail.com", "ADMIN");
    }

    @Test void aMemberWhoHasNotSignedInHasNoAccount() {
        String id = pending();
        assertThat(service.detail(id).members()).extracting(m -> m.account()).containsOnly("NONE");
    }

    @Autowired jakarta.persistence.EntityManagerFactory emf;

    @Test void listReadsMembersInOneQuery() {
        for (String contact : List.of("a.one@gmail.com", "b.two@gmail.com", "c.three@gmail.com"))
            service.submit(application(contact, List.of(
                new ApplicantMember("Trần Văn Bình", "binh." + contact, WorkspaceRole.REVIEWER),
                new ApplicantMember("Lê Minh Châu", "chau." + contact, WorkspaceRole.PRODUCER))));
        var stats = emf.unwrap(org.hibernate.SessionFactory.class).getStatistics();
        stats.setStatisticsEnabled(true);
        stats.clear();
        try {
            var all = service.list(null);
            assertThat(all).hasSize(3).allSatisfy(s -> assertThat(s.people()).isEqualTo(3));
            assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
        } finally {
            stats.setStatisticsEnabled(false);
        }
    }

    @Autowired org.springframework.transaction.PlatformTransactionManager txManager;

    /**
     * Two forms for one contact sent at the same moment: both pass the "already pending?" check,
     * so only the database can refuse the second. It must come back as the same 409, not a 500.
     */
    @Test void aSecondPendingApplicationSentAtTheSameMomentIs409() throws Exception {
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        var inserted = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        try {
            var first = pool.submit(() -> new org.springframework.transaction.support.TransactionTemplate(txManager).executeWithoutResult(s -> {
                jdbc.update("insert into workspace_applications(id,organization_name,team_name,contact_name,contact_email,"
                    + "contact_phone,purpose,status,version,created_at,updated_at) values (?::uuid,'THPT A','Tổ A','Lan',"
                    + "'lan.nguyen@gmail.com','0901234567','x','PENDING',0,now(),now())", java.util.UUID.randomUUID().toString());
                inserted.countDown();
                try { release.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }));
            inserted.await();
            var second = pool.submit(() -> service.submit(application("lan.nguyen@gmail.com", reviewerAndProducer())));
            try { second.get(2, java.util.concurrent.TimeUnit.SECONDS); } catch (java.util.concurrent.TimeoutException waitsOnTheIndex) { }
            release.countDown();
            first.get(10, java.util.concurrent.TimeUnit.SECONDS);

            assertThatThrownBy(() -> second.get(10, java.util.concurrent.TimeUnit.SECONDS))
                .hasCauseInstanceOf(ApiException.class)
                .satisfies(e -> {
                    ApiException api = (ApiException) e.getCause();
                    assertThat(status(api)).isEqualTo(409);
                    assertThat(api.getMessage()).isEqualTo("Đã có một đơn đang chờ duyệt cho email này.");
                });
            assertThat(applications.count()).isEqualTo(1);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test void aContactWithARefusedApplicationMayApplyAgain() {
        String id = pending();
        service.reject(id, new RejectApplication(version(id), "Thiếu thông tin"), "admin-1");
        assertThat(service.submit(application("lan.nguyen@gmail.com", reviewerAndProducer()))).isTrue();
        assertThat(applications.count()).isEqualTo(2);
    }

    @Test void pendingApplicationAloneGrantsNothing() {
        service.submit(application("lan.nguyen@gmail.com", reviewerAndProducer()));
        assertThat(whitelist.findByEmail("lan.nguyen@gmail.com")).isEmpty();
        assertThat(whitelist.findByEmail("binh.tran@gmail.com")).isEmpty();
    }
}
