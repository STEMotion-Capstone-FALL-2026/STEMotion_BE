package com.stemotion.domain.workspace.service;

import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.service.GoogleAuthService;
import com.stemotion.domain.notification.InAppNotificationService;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.ApplicantMember;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.ApplicationSummary;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.SubmitApplication;
import com.stemotion.domain.workspace.entity.WorkspaceApplication;
import com.stemotion.domain.workspace.entity.WorkspaceRole;
import com.stemotion.domain.workspace.repository.WorkspaceApplicationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Workspace applications: an organisation applies from the public form, an administrator approves
 * or refuses, then creates the workspace from it. See docs/WORKSPACE_REQUEST_DESIGN_2026-12-15.md.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceApplicationService {
    static final int MIN_PEOPLE = 3;
    static final int MAX_PEOPLE = 15;
    private static final Map<WorkspaceRole, String> ROLE_NAMES = Map.of(
        WorkspaceRole.WRITER, "Biên kịch", WorkspaceRole.REVIEWER, "Duyệt", WorkspaceRole.PRODUCER, "Sản xuất");

    private final WorkspaceApplicationRepository applications;
    private final InAppNotificationService notices;

    /** Stores the application as PENDING; a filled honeypot is accepted silently and stores nothing. */
    @Transactional
    public void submit(SubmitApplication body) {
        if (body.website() != null && !body.website().isBlank()) {
            log.info("workspace_application action=HONEYPOT");
            return;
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
        applications.saveAndFlush(application);

        notices.announceToAdministrators("WORKSPACE_APPLICATION_SUBMITTED",
            "Đơn đăng ký workspace mới: " + application.getOrganizationName() + " · " + application.getTeamName(),
            application.getContactName() + " gửi đơn cho " + people + " người.");
        log.info("workspace_application action=SUBMIT applicationId={} people={}", application.getId(), people);
    }

    @Transactional(readOnly = true)
    public List<ApplicationSummary> list(WorkspaceApplication.Status status) {
        var rows = status == null ? applications.findAllByOrderByCreatedAtDesc() : applications.findByStatusOrderByCreatedAtDesc(status);
        return rows.stream().map(a -> new ApplicationSummary(a.getId(), a.getOrganizationName(), a.getTeamName(),
            a.getContactName(), a.getContactEmail(), a.getStatus(), a.getMembers().size(), a.getCreatedAt())).toList();
    }
}
