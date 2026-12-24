package com.stemotion.domain.workspace.service;

import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.entity.GoogleWhitelist;
import com.stemotion.domain.auth.entity.SystemRole;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.repository.GoogleWhitelistRepository;
import com.stemotion.domain.auth.service.GoogleAuthService;
import com.stemotion.domain.auth.service.GoogleWhitelistService;
import com.stemotion.domain.notification.InAppNotificationService;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.ApplicantMember;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.ApplicationDetail;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.ApplicationSummary;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.MemberState;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.RejectApplication;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.SubmitApplication;
import com.stemotion.domain.workspace.entity.WorkspaceApplication;
import com.stemotion.domain.workspace.entity.WorkspaceRole;
import com.stemotion.domain.workspace.repository.WorkspaceApplicationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Workspace applications: an organisation applies from the public form, an administrator approves
 * or refuses. Approving opens the workspace at once, led by the contact. See docs/WORKSPACE_REQUEST_DESIGN_2026-12-15.md.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceApplicationService {
    static final int MIN_PEOPLE = 3;
    static final int MAX_PEOPLE = 15;
    static final String PENDING_CONTACT_INDEX = "uk_workspace_applications_pending_contact";
    private static final Map<WorkspaceRole, String> ROLE_NAMES = Map.of(
        WorkspaceRole.WRITER, "Biên kịch", WorkspaceRole.REVIEWER, "Duyệt", WorkspaceRole.PRODUCER, "Sản xuất");

    private final WorkspaceApplicationRepository applications;
    private final InAppNotificationService notices;
    private final GoogleWhitelistRepository whitelist;
    private final GoogleWhitelistService whitelistService;
    private final WorkspaceService workspaces;
    private final WorkspaceMembershipService membership;

    /**
     * Stores the application as PENDING and returns true; a filled honeypot is accepted silently,
     * stores nothing and returns false.
     */
    @Transactional
    public boolean submit(SubmitApplication body) {
        if (body.website() != null && !body.website().isBlank()) {
            log.info("workspace_application action=HONEYPOT");
            return false;
        }
        List<ApplicantMember> others = body.members() == null ? List.of() : body.members();
        int people = others.size() + 1;
        if (people < MIN_PEOPLE || people > MAX_PEOPLE)
            throw ApiException.badRequest("Đội cần từ 3 đến 15 người, tính cả người đại diện.");

        String contactEmail = GoogleAuthService.gmail(body.contactEmail());
        Set<String> seen = new HashSet<>(Set.of(contactEmail));
        Set<WorkspaceRole> roles = EnumSet.noneOf(WorkspaceRole.class);
        if (body.contactRole() == null) throw ApiException.badRequest("Vui lòng chọn vai của người đại diện.");
        roles.add(body.contactRole());
        List<String> emails = new ArrayList<>();
        for (ApplicantMember member : others) {
            String email = GoogleAuthService.gmail(member.email());
            if (!seen.add(email)) throw ApiException.badRequest("Gmail " + email + " xuất hiện nhiều lần trong đơn.");
            if (member.role() == null) throw ApiException.badRequest("Vui lòng chọn vai cho " + member.fullName() + ".");
            roles.add(member.role());
            emails.add(email);
        }
        List<String> missing = EnumSet.complementOf(EnumSet.copyOf(roles)).stream().map(ROLE_NAMES::get).toList();
        if (!missing.isEmpty()) throw ApiException.badRequest("Còn thiếu vai: " + String.join(", ", missing) + ".");
        if (applications.existsByContactEmailAndStatus(contactEmail, WorkspaceApplication.Status.PENDING))
            throw ApiException.conflict("Đã có một đơn đang chờ duyệt cho email này.");

        WorkspaceApplication application = new WorkspaceApplication();
        application.setOrganizationName(body.organizationName().trim());
        application.setTeamName(body.teamName().trim());
        application.setContactName(body.contactName().trim());
        application.setContactEmail(contactEmail);
        application.setContactPhone(body.contactPhone().trim());
        application.setPurpose(body.purpose().trim());
        application.addMember(body.contactName().trim(), contactEmail, body.contactRole(), true);
        for (int i = 0; i < others.size(); i++)
            application.addMember(others.get(i).fullName().trim(), emails.get(i), others.get(i).role(), false);
        try {
            applications.saveAndFlush(application);
        } catch (DataIntegrityViolationException e) {
            // Two forms for one contact at the same moment both passed the check above; V35's
            // partial unique index refuses the second.
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(PENDING_CONTACT_INDEX))
                throw ApiException.conflict("Đã có một đơn đang chờ duyệt cho email này.");
            throw e;
        }

        notices.announceToAdministrators("WORKSPACE_APPLICATION_SUBMITTED",
            "Đơn đăng ký tổ mới: " + application.getOrganizationName() + " · " + application.getTeamName(),
            application.getContactName() + " gửi đơn cho " + people + " người.");
        log.info("workspace_application action=SUBMIT applicationId={} people={}", application.getId(), people);
        return true;
    }

    @Transactional(readOnly = true)
    public List<ApplicationSummary> list(WorkspaceApplication.Status status) {
        var rows = status == null ? applications.findAllByOrderByCreatedAtDesc() : applications.findByStatusOrderByCreatedAtDesc(status);
        return rows.stream().map(a -> new ApplicationSummary(a.getId(), a.getOrganizationName(), a.getTeamName(),
            a.getContactName(), a.getContactEmail(), a.getStatus(), a.getMembers().size(), a.getCreatedAt())).toList();
    }

    @Transactional(readOnly = true)
    public ApplicationDetail detail(String id) {
        return toDetail(applications.findById(id).orElseThrow(() -> ApiException.notFound("Workspace application", id)));
    }

    /**
     * Opens the workspace of the application: people who have an account are seated now, the others when
     * they first sign in with their Gmail (which this allows), and the contact leads. From here on the
     * Leader manages the workspace. A Gmail that cannot join stops the approval before anything is
     * written, so the administrator decides about it first.
     */
    @Transactional
    public ApplicationDetail approve(String id, long version, String adminId) {
        WorkspaceApplication application = lock(id, version);
        // APPROVED: accepted before approving opened the workspace; approving again opens it.
        if (application.getStatus() != WorkspaceApplication.Status.PENDING
                && application.getStatus() != WorkspaceApplication.Status.APPROVED)
            throw ApiException.conflict("Đơn này đã được xử lý.");
        requireEveryoneCanJoin(application);

        String workspaceId = workspaces.open(workspaceName(application), application.getTeamName(), adminId).getId();
        for (var person : application.getMembers())
            membership.place(workspaceId, person.getFullName(), person.getEmail(), person.getRole(), person.isContact(), adminId);
        application.setWorkspaceId(workspaceId);
        review(application, WorkspaceApplication.Status.WORKSPACE_CREATED, adminId);
        log.info("workspace_application action=APPROVE applicationId={} workspaceId={} adminId={}", id, workspaceId, adminId);
        return toDetail(application);
    }

    private void requireEveryoneCanJoin(WorkspaceApplication application) {
        List<MemberState> people = states(application);
        refuse(people.stream().filter(p -> "REVOKED".equals(p.whitelist())),
            "Gmail đã bị thu hồi quyền đăng nhập: ", ". Khôi phục trong danh sách Gmail được phép trước khi duyệt.");
        refuse(people.stream().filter(p -> "INACTIVE".equals(p.account())),
            "Tài khoản đang bị khóa: ", ". Mở khóa ở mục Người dùng trước khi duyệt.");
        refuse(people.stream().filter(p -> "ADMIN".equals(p.account())),
            "Tài khoản quản trị hệ thống không làm thành viên của tổ: ", ". Từ chối đơn và nêu lý do này.");
    }

    private static void refuse(java.util.stream.Stream<MemberState> people, String before, String after) {
        String emails = people.map(MemberState::email).collect(Collectors.joining(", "));
        if (!emails.isEmpty()) throw ApiException.conflict(before + emails + after);
    }

    /** "Organisation · Team", within the 255 characters of a workspace name. */
    static String workspaceName(WorkspaceApplication application) {
        String team = " · " + application.getTeamName();
        String organization = application.getOrganizationName();
        int room = 255 - team.length();
        return (organization.length() > room ? organization.substring(0, room).strip() : organization) + team;
    }

    @Transactional
    public ApplicationDetail reject(String id, RejectApplication body, String adminId) {
        WorkspaceApplication application = lockPending(id, body.version());
        application.setRejectReason(body.reason().trim());
        review(application, WorkspaceApplication.Status.REJECTED, adminId);
        log.info("workspace_application action=REJECT applicationId={} adminId={}", id, adminId);
        return toDetail(application);
    }

    private WorkspaceApplication lockPending(String id, long version) {
        WorkspaceApplication application = lock(id, version);
        if (application.getStatus() != WorkspaceApplication.Status.PENDING)
            throw ApiException.conflict("Đơn này đã được xử lý.");
        return application;
    }

    private WorkspaceApplication lock(String id, long version) {
        WorkspaceApplication application = applications.lockById(id)
            .orElseThrow(() -> ApiException.notFound("Workspace application", id));
        if (application.getVersion() != version)
            throw ApiException.conflict("Đơn đã được cập nhật. Vui lòng tải lại.");
        return application;
    }

    private void review(WorkspaceApplication application, WorkspaceApplication.Status status, String adminId) {
        application.setStatus(status);
        application.setReviewedBy(adminId);
        application.setReviewedAt(LocalDateTime.now());
        applications.saveAndFlush(application);
    }

    private Map<String, GoogleWhitelist> byEmail(List<String> emails) {
        return whitelist.findByEmailIn(emails).stream().collect(Collectors.toMap(GoogleWhitelist::getEmail, Function.identity()));
    }

    /** Who can be seated: an active account that is not a system administrator. */
    private static String account(User user) {
        if (user == null) return "NONE";
        if (user.getSystemRole() == SystemRole.ADMIN) return "ADMIN";
        return user.getStatus() == User.UserStatus.ACTIVE ? "READY" : "INACTIVE";
    }

    private List<MemberState> states(WorkspaceApplication a) {
        Map<String, GoogleWhitelist> grants = byEmail(a.getMembers().stream().map(m -> m.getEmail()).toList());
        return a.getMembers().stream().map(m -> {
            GoogleWhitelist w = grants.get(m.getEmail());
            String state = w == null ? "NONE" : w.isActive() ? "ACTIVE" : "REVOKED";
            User user = membership.account(m.getEmail(), w).orElse(null);
            return new MemberState(m.getFullName(), m.getEmail(), m.getRole(), m.isContact(), state,
                user == null ? null : user.getId(), account(user));
        }).toList();
    }

    private ApplicationDetail toDetail(WorkspaceApplication a) {
        return new ApplicationDetail(a.getId(), a.getOrganizationName(), a.getTeamName(), a.getContactName(),
            a.getContactEmail(), a.getContactPhone(), a.getPurpose(), a.getStatus(), a.getRejectReason(),
            a.getReviewedBy(), a.getReviewedAt(), a.getWorkspaceId(), a.getVersion(), a.getCreatedAt(), states(a));
    }
}
