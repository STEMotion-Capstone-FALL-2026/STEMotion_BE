package com.stemotion.domain.workspace.service;

import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.entity.GoogleWhitelist;
import com.stemotion.domain.auth.entity.SystemRole;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.repository.GoogleWhitelistRepository;
import com.stemotion.domain.auth.repository.UserRepository;
import com.stemotion.domain.auth.service.AccountNames;
import com.stemotion.domain.auth.service.GoogleAuthService;
import com.stemotion.domain.auth.service.GoogleWhitelistService;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberByLoginRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberResult;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.PendingMemberResponse;
import com.stemotion.domain.workspace.entity.WorkspacePendingMember;
import com.stemotion.domain.workspace.entity.WorkspaceRole;
import com.stemotion.domain.workspace.repository.WorkspacePendingMemberRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * How people get into a workspace without an administrator: the Leader adds them by Gmail or account
 * name. Someone who has an account is seated at once; a Gmail without one is allowed to sign in and
 * its seat waits (V39) until the first sign-in, which seats the person by itself.
 *
 * <p>Lock order everywhere: the whitelist row, then the workspace row, as a Google sign-in does.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceMembershipService {

    /** Every waiting seat sends an email to someone outside the system, so their number is bounded. */
    static final int MAX_WAITING = 15;

    private final WorkspaceService workspaces;
    private final WorkspacePendingMemberRepository waiting;
    private final UserRepository users;
    private final GoogleWhitelistRepository whitelist;
    private final GoogleWhitelistService whitelistService;

    /** The Leader adds one person (controller checks the caller leads this workspace). */
    @Transactional
    public AddMemberResult add(String workspaceId, AddMemberByLoginRequest request, String leaderId) {
        String login = request.login().trim().toLowerCase(Locale.ROOT);
        if (!login.contains("@")) {
            String username = AccountNames.username(login);
            User user = users.findByUsername(username).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                "ACCOUNT_NOT_FOUND", "Không có tài khoản nào tên " + username + ". Nếu người này chưa có tài khoản, hãy nhập Gmail của họ."));
            return seated(workspaceId, user, request.role());
        }
        GoogleWhitelist grant = whitelist.lockByEmail(login).orElse(null);
        requireNotRevoked(grant, login);
        Optional<User> account = account(login, grant);
        if (account.isPresent()) return seated(workspaceId, account.get(), request.role());

        String email = GoogleAuthService.gmail(login);
        workspaces.lockForSeats(workspaceId);
        if (waiting.existsByWorkspaceIdAndEmail(workspaceId, email))
            throw ApiException.conflict("Gmail này đã được thêm và đang chờ đăng nhập lần đầu.");
        if (waiting.countByWorkspaceId(workspaceId) >= MAX_WAITING)
            throw ApiException.conflict("Tổ đang có " + MAX_WAITING + " người chờ đăng nhập lần đầu. Hãy hủy bớt trước khi thêm người mới.");
        if (grant == null) whitelistService.add(email, leaderId);
        WorkspacePendingMember row = wait(workspaceId, null, email, request.role(), false, leaderId);
        log.info("workspace_member action=ADD_WAITING workspaceId={} pendingId={} by={}", workspaceId, row.getId(), leaderId);
        return new AddMemberResult(null, PendingMemberResponse.from(row, false));
    }

    /**
     * Seats one person of an approved application, or keeps the seat until they sign in. The caller
     * has already refused revoked, locked and administrator accounts.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void place(String workspaceId, String fullName, String email, WorkspaceRole role, boolean leader, String adminId) {
        GoogleWhitelist grant = whitelist.lockByEmail(email).orElse(null);
        Optional<User> account = account(email, grant);
        if (account.isPresent() && workspaces.seatWaiting(workspaceId, account.get(), role, leader)) return;
        if (grant == null) whitelistService.add(email, adminId);
        wait(workspaceId, fullName, email, role, leader, adminId);
    }

    /**
     * Part of a Google sign-in: gives the person the seats kept for their Gmail. A seat that cannot be
     * given now (workspace archived, or the person acted there in another role) keeps waiting; it
     * never refuses the sign-in.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void seatOnSignIn(User user, String email) {
        if (user.getSystemRole() == SystemRole.ADMIN) return;
        for (WorkspacePendingMember row : waiting.findByEmailOrderByWorkspaceIdAsc(email)) {
            boolean seated = workspaces.seatWaiting(row.getWorkspaceId(), user, row.getRole(), row.isLeader());
            if (seated) waiting.delete(row);
            log.info("workspace_member action={} workspaceId={} userId={}", seated ? "SEATED_ON_SIGN_IN" : "STILL_WAITING",
                row.getWorkspaceId(), user.getId());
        }
    }

    @Transactional(readOnly = true)
    public List<PendingMemberResponse> waitingFor(String workspaceId) {
        workspaces.getOrThrow(workspaceId);
        List<WorkspacePendingMember> rows = waiting.findByWorkspaceIdOrderByCreatedAtAsc(workspaceId);
        if (rows.isEmpty()) return List.of();
        Set<String> revoked = whitelist.findByEmailIn(rows.stream().map(WorkspacePendingMember::getEmail).toList()).stream()
            .filter(grant -> !grant.isActive()).map(GoogleWhitelist::getEmail).collect(Collectors.toSet());
        return rows.stream().map(row -> PendingMemberResponse.from(row, revoked.contains(row.getEmail()))).toList();
    }

    @Transactional
    public void cancelWaiting(String workspaceId, String pendingId, String leaderId) {
        workspaces.lockForSeats(workspaceId);
        WorkspacePendingMember row = waiting.findById(pendingId).filter(r -> r.getWorkspaceId().equals(workspaceId))
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PENDING_MEMBER_NOT_FOUND",
                "Người này không còn trong danh sách chờ. Có thể họ đã đăng nhập và vào tổ."));
        waiting.delete(row);
        log.info("workspace_member action=CANCEL_WAITING workspaceId={} pendingId={} by={}", workspaceId, pendingId, leaderId);
    }

    /**
     * The account a Gmail belongs to: the one linked to it by Google, else a migrated account that
     * uses this address as its username. The profile's email field is never used: nobody verified it.
     */
    Optional<User> account(String email, GoogleWhitelist grant) {
        if (grant != null && grant.getIdentity() != null) return Optional.of(grant.getIdentity().getUser());
        return users.findByUsername(email);
    }

    private static void requireNotRevoked(GoogleWhitelist grant, String email) {
        if (grant != null && !grant.isActive())
            throw new ApiException(HttpStatus.CONFLICT, "GMAIL_REVOKED",
                "Quản trị viên đã thu hồi quyền đăng nhập của " + email + ". Hãy liên hệ quản trị viên để khôi phục.");
    }

    private AddMemberResult seated(String workspaceId, User user, WorkspaceRole role) {
        if (user.getSystemRole() == SystemRole.ADMIN)
            throw ApiException.conflict("Tài khoản quản trị hệ thống không làm thành viên của tổ.");
        if (user.getStatus() != User.UserStatus.ACTIVE)
            throw ApiException.conflict("Tài khoản này đang bị khóa. Quản trị viên phải mở khóa trước khi thêm vào tổ.");
        return new AddMemberResult(workspaces.addMember(workspaceId, new AddMemberRequest(user.getId(), role, false)), null);
    }

    private WorkspacePendingMember wait(String workspaceId, String fullName, String email, WorkspaceRole role,
                                        boolean leader, String invitedBy) {
        WorkspacePendingMember row = new WorkspacePendingMember();
        row.setWorkspaceId(workspaceId);
        row.setFullName(fullName);
        row.setEmail(email);
        row.setRole(role);
        row.setLeader(leader);
        row.setInvitedBy(invitedBy);
        return waiting.saveAndFlush(row);
    }
}
