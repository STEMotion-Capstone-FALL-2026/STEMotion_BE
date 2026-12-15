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
@Import({WorkspaceApplicationService.class, GoogleWhitelistService.class})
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

    @MockBean WorkspaceService workspaceService;
    @MockBean NotificationService emails;
    @MockBean InAppNotificationService notices;

    @Autowired WorkspaceApplicationService service;
    @Autowired WorkspaceApplicationRepository applications;
    @Autowired GoogleWhitelistRepository whitelist;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void clean() {
        jdbc.update("delete from workspace_application_members");
        jdbc.update("delete from workspace_applications");
        jdbc.update("delete from google_identities");
        jdbc.update("delete from google_login_whitelist");
    }

    @Autowired com.stemotion.domain.auth.repository.UserRepository users;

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
        var user = users.save(com.stemotion.domain.auth.entity.User.builder().fullName("Đã đăng nhập")
            .email(java.util.UUID.randomUUID() + "@test.invalid")
            .systemRole(com.stemotion.domain.auth.entity.SystemRole.USER)
            .status(com.stemotion.domain.auth.entity.User.UserStatus.ACTIVE).build());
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

    @Test void approveWhitelistsEveryEmailAndMarksApproved() {
        String id = pending();
        var detail = service.approve(id, version(id), "admin-1");

        assertThat(detail.status()).isEqualTo(WorkspaceApplication.Status.APPROVED);
        assertThat(detail.reviewedBy()).isEqualTo("admin-1");
        assertThat(detail.reviewedAt()).isNotNull();
        for (String email : List.of("lan.nguyen@gmail.com", "binh.tran@gmail.com", "chau.le@gmail.com")) {
            var w = whitelist.findByEmail(email);
            assertThat(w).as(email).isPresent();
            assertThat(w.get().isActive()).isTrue();
            assertThat(w.get().getCreatedBy()).isEqualTo("admin-1");
        }
        assertThat(detail.members()).allSatisfy(m -> {
            assertThat(m.whitelist()).isEqualTo("ACTIVE");
            assertThat(m.userId()).isNull();
        });
    }

    @Test void approveKeepsAlreadyActiveEmailAndShowsItsUser() {
        var existing = whitelisted("binh.tran@gmail.com", "ACTIVE");
        String userId = signedIn(existing);
        String id = pending();

        var detail = service.approve(id, version(id), "admin-1");

        assertThat(whitelist.count()).isEqualTo(3);
        assertThat(whitelist.findByEmail("binh.tran@gmail.com").get().getCreatedBy()).isEqualTo("seed");
        var binh = detail.members().stream().filter(m -> m.email().equals("binh.tran@gmail.com")).findFirst().orElseThrow();
        assertThat(binh.whitelist()).isEqualTo("ACTIVE");
        assertThat(binh.userId()).isEqualTo(userId);
    }

    @Test void approveRefusesWhenAnEmailIsRevoked() {
        whitelisted("chau.le@gmail.com", "REVOKED");
        String id = pending();

        assertThatThrownBy(() -> service.approve(id, version(id), "admin-1"))
            .isInstanceOfSatisfying(ApiException.class, e -> {
                assertThat(status(e)).isEqualTo(409);
                assertThat(e.getMessage()).contains("chau.le@gmail.com");
            });
        assertThat(whitelist.count()).isEqualTo(1);
        assertThat(service.detail(id).status()).isEqualTo(WorkspaceApplication.Status.PENDING);
        assertThat(service.detail(id).members()).filteredOn(m -> m.email().equals("chau.le@gmail.com"))
            .extracting(m -> m.whitelist()).containsExactly("REVOKED");
    }

    @Test void approveWithStaleVersionIsRefused() {
        String id = pending();
        long stale = version(id);
        service.approve(id, stale, "admin-1");
        long before = whitelist.count();

        assertThatThrownBy(() -> service.approve(id, stale, "admin-2"))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(409));
        assertThat(whitelist.count()).isEqualTo(before);
        assertThat(service.detail(id).reviewedBy()).isEqualTo("admin-1");
    }

    @Test void approveOrRejectOnlyFromPending() {
        String id = pending();
        service.approve(id, version(id), "admin-1");
        long now = version(id);
        assertThatThrownBy(() -> service.approve(id, now, "admin-1"))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(409));
        assertThatThrownBy(() -> service.reject(id, new RejectApplication(now, "Thiếu thông tin"), "admin-1"))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(409));
        assertThat(service.detail(id).status()).isEqualTo(WorkspaceApplication.Status.APPROVED);
    }

    @Test void rejectStoresReason() {
        String id = pending();
        var detail = service.reject(id, new RejectApplication(version(id), "  Chưa xác minh được trường  "), "admin-1");

        assertThat(detail.status()).isEqualTo(WorkspaceApplication.Status.REJECTED);
        assertThat(detail.rejectReason()).isEqualTo("Chưa xác minh được trường");
        assertThat(detail.reviewedBy()).isEqualTo("admin-1");
        assertThat(whitelist.count()).isZero();
    }

    @Test void detailOfUnknownApplicationIs404() {
        assertThatThrownBy(() -> service.detail(java.util.UUID.randomUUID().toString()))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(404));
    }

    static com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceRequest team() {
        return new com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceRequest("THPT Nguyễn Du · Tổ KHTN", "Tổ KHTN",
            "u-lan", WorkspaceRole.WRITER, List.of());
    }

    @Test void createWorkspaceFromApprovedApplication() {
        String id = pending();
        service.approve(id, version(id), "admin-1");
        org.mockito.Mockito.when(workspaceService.create(team(), "admin-1")).thenReturn(
            new com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceResponse("w1", "THPT Nguyễn Du · Tổ KHTN", "Tổ KHTN",
                3, 0, null, null, null, null, null));

        var created = service.createWorkspace(id, team(), "admin-1");

        assertThat(created.id()).isEqualTo("w1");
        var detail = service.detail(id);
        assertThat(detail.status()).isEqualTo(WorkspaceApplication.Status.WORKSPACE_CREATED);
        assertThat(detail.workspaceId()).isEqualTo("w1");
    }

    @Test void createWorkspaceOnlyFromApproved() {
        String id = pending();
        assertThatThrownBy(() -> service.createWorkspace(id, team(), "admin-1"))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(409));
        org.mockito.Mockito.verifyNoInteractions(workspaceService);
    }

    @Test void createWorkspaceFailureLeavesApplicationApproved() {
        String id = pending();
        service.approve(id, version(id), "admin-1");
        org.mockito.Mockito.when(workspaceService.create(team(), "admin-1"))
            .thenThrow(ApiException.badRequest("Thiếu vai Sản xuất"));

        assertThatThrownBy(() -> service.createWorkspace(id, team(), "admin-1"))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(status(e)).isEqualTo(400));
        var detail = service.detail(id);
        assertThat(detail.status()).isEqualTo(WorkspaceApplication.Status.APPROVED);
        assertThat(detail.workspaceId()).isNull();
    }

    @Test void pendingApplicationAloneGrantsNothing() {
        service.submit(application("lan.nguyen@gmail.com", reviewerAndProducer()));
        assertThat(whitelist.findByEmail("lan.nguyen@gmail.com")).isEmpty();
        assertThat(whitelist.findByEmail("binh.tran@gmail.com")).isEmpty();
    }
}
