package com.stemotion.domain.workspace;

import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.repository.GoogleWhitelistRepository;
import com.stemotion.domain.auth.service.GoogleWhitelistService;
import com.stemotion.domain.notification.InAppNotificationService;
import com.stemotion.domain.notification.NotificationService;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.ApplicantMember;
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
        service.submit(bot);
        assertThat(applications.count()).isZero();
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

    @Test void pendingApplicationAloneGrantsNothing() {
        service.submit(application("lan.nguyen@gmail.com", reviewerAndProducer()));
        assertThat(whitelist.findByEmail("lan.nguyen@gmail.com")).isEmpty();
        assertThat(whitelist.findByEmail("binh.tran@gmail.com")).isEmpty();
    }
}
