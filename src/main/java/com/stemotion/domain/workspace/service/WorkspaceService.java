package com.stemotion.domain.workspace.service;

import com.stemotion.domain.auth.entity.SystemRole;

import com.stemotion.domain.workspace.entity.WorkspaceRole;

import com.stemotion.core.enums.StemEnums.MemberStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.repository.UserRepository;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.core.enums.StemEnums.WorkspaceStatus;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.ChangeWorkspaceStatusRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.MemberResponse;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.UpdateMemberRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceResponse;
import com.stemotion.domain.workspace.entity.Workspace;
import com.stemotion.domain.workspace.entity.WorkspaceMember;
import com.stemotion.domain.workspace.repository.WorkspaceMemberRepository;
import com.stemotion.domain.workspace.repository.WorkspaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Subject departments ("tổ bộ môn") and their memberships.
 *
 * <p>A workspace starts from an approved application, or from an administrator's form, with at least
 * three people covering WRITER, REVIEWER and PRODUCER. From then on its Leader manages the members:
 * adds and removes them, switches them off, hands over the designation. An administrator only appoints
 * a Leader when the workspace has none who can act. A member's role is fixed from the moment they join
 * until they leave (BR-NEW-A): nobody, leader or administrator, changes it, so no one can move from
 * writing a piece of content to deciding on it. No change may leave a covered production role
 * without an active member. A workspace has exactly one Leader: appointing another member transfers
 * the designation in the same transaction, so there is never a second Leader nor a moment without one. A workspace is never deleted (BR-NEW-D): it is ACTIVE, INACTIVE or
 * ARCHIVED, and anything but ACTIVE is read-only (see {@link WorkspaceGuard}).
 */
@Service
@RequiredArgsConstructor
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final ClipProjectRepository projectRepository;
    private final UserRepository userRepository;

    /** Absent when STEM is switched off for the whole system. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.stemotion.domain.stem.StemService stem;

    @Transactional(readOnly = true)
    public List<WorkspaceResponse> findAll() {
        List<Workspace> workspaces = workspaceRepository.findAllByOrderByNameAsc();
        Counts counts = counts(workspaces.stream().map(Workspace::getId).toList());
        return workspaces.stream().map(workspace -> counts.response(workspace, null, null)).toList();
    }

    /**
     * The user's active seats. Member and project counts are two grouped queries for all of them
     * (DB performance plan 2.3), not two counts per workspace.
     */
    @Transactional(readOnly = true)
    public List<WorkspaceResponse> findMine(String userId) {
        List<WorkspaceMember> seats = memberRepository.findWithWorkspaceByUserId(userId).stream()
            .filter(member -> member.getStatus() == MemberStatus.ACTIVE)
            .toList();
        Counts counts = counts(seats.stream().map(member -> member.getWorkspace().getId()).toList());
        return seats.stream()
            .map(member -> counts.response(member.getWorkspace(), member.getRole(), member.isLeader()))
            .toList();
    }

    /** Member and project counts of several workspaces, read with one grouped query each. */
    private Counts counts(java.util.Collection<String> workspaceIds) {
        if (workspaceIds.isEmpty()) return new Counts(java.util.Map.of(), java.util.Map.of());
        return new Counts(toMap(memberRepository.countByWorkspaceIds(workspaceIds)),
            toMap(projectRepository.countByWorkspaceIds(workspaceIds)));
    }

    private static java.util.Map<String, Long> toMap(List<Object[]> rows) {
        java.util.Map<String, Long> map = new java.util.HashMap<>();
        for (Object[] row : rows) map.put(String.valueOf(row[0]), ((Number) row[1]).longValue());
        return map;
    }

    private record Counts(java.util.Map<String, Long> members, java.util.Map<String, Long> projects) {
        WorkspaceResponse response(Workspace workspace, WorkspaceRole myRole, Boolean isLeader) {
            return new WorkspaceResponse(workspace.getId(), workspace.getName(), workspace.getDepartment(),
                members.getOrDefault(workspace.getId(), 0L), projects.getOrDefault(workspace.getId(), 0L),
                myRole, isLeader, workspace.getStatus(), workspace.getStatusReason(), workspace.getStatusChangedAt());
        }
    }

    /**
     * Workspaces a user can open: an administrator manages every department, so sees all of them
     * (with their own seat where they have one); anyone else sees their active memberships.
     */
    @Transactional(readOnly = true)
    public List<WorkspaceResponse> findVisible(String userId) {
        boolean admin = userRepository.findById(userId)
            .map(user -> user.getSystemRole() == SystemRole.ADMIN).orElse(false);
        if (!admin) return findMine(userId);
        var seats = memberRepository.findWithWorkspaceByUserId(userId).stream()
            .filter(member -> member.getStatus() == MemberStatus.ACTIVE)
            .collect(java.util.stream.Collectors.toMap(member -> member.getWorkspace().getId(), member -> member, (a, b) -> a));
        List<Workspace> workspaces = workspaceRepository.findAllByOrderByNameAsc();
        Counts counts = counts(workspaces.stream().map(Workspace::getId).toList());
        return workspaces.stream().map(workspace -> {
            WorkspaceMember seat = seats.get(workspace.getId());
            return counts.response(workspace, seat == null ? null : seat.getRole(), seat == null ? null : seat.isLeader());
        }).toList();
    }

    @Transactional(readOnly = true)
    public WorkspaceResponse findById(String id) {
        return toResponse(getOrThrow(id));
    }

    /**
     * Admin creates a workspace and immediately seats the designated leader.
     */
    @Transactional
    public WorkspaceResponse create(WorkspaceRequest request, String currentUserId) {
        User creator = userRepository.findById(currentUserId)
            .orElseThrow(() -> ApiException.notFound("User", currentUserId));

        List<AddMemberRequest> seats = new java.util.ArrayList<>();
        seats.add(new AddMemberRequest(request.leaderUserId(),
            request.leaderRole() != null ? request.leaderRole() : WorkspaceRole.WRITER, true));
        if (request.members() != null) {
            if (request.members().stream().anyMatch(m -> Boolean.TRUE.equals(m.leader()))) {
                throw ApiException.badRequest("A workspace has exactly one Leader, given by leaderUserId; "
                    + "no other member may be marked as Leader");
            }
            seats.addAll(request.members());
        }

        // Everything is checked before the workspace row exists, and it is one transaction,
        // so a refused team never leaves a workspace behind.
        java.util.Set<String> seen = new java.util.HashSet<>();
        List<User> people = new java.util.ArrayList<>();
        for (AddMemberRequest seat : seats) {
            if (!seen.add(seat.userId())) {
                throw ApiException.badRequest("User " + seat.userId() + " is listed more than once");
            }
            productionRole(seat.role());
            people.add(activeUser(seat.userId()));
        }
        requireFullTeam(seats.stream().map(AddMemberRequest::role).toList());

        // Flushed: the STEM settings row below is plain SQL and refers to it.
        Workspace workspace = workspaceRepository.saveAndFlush(Workspace.builder()
            .name(request.name())
            .department(request.department())
            .createdBy(creator)
            .build());
        if (stem != null) stem.onWorkspaceCreated(workspace.getId());

        for (int i = 0; i < seats.size(); i++) {
            memberRepository.save(WorkspaceMember.builder()
                .workspace(workspace)
                .user(people.get(i))
                .role(seats.get(i).role())
                .isLeader(Boolean.TRUE.equals(seats.get(i).leader()))
                .status(MemberStatus.ACTIVE)
                .build());
        }

        return toResponse(workspace);
    }

    /** Production roles a workspace must cover (master update plan M11). */
    public static final java.util.Set<WorkspaceRole> PRODUCTION_ROLES =
        java.util.EnumSet.of(WorkspaceRole.WRITER, WorkspaceRole.REVIEWER, WorkspaceRole.PRODUCER);
    public static final int MIN_MEMBERS = 3;

    static void requireFullTeam(List<WorkspaceRole> roles) {
        if (roles.size() < MIN_MEMBERS) {
            throw ApiException.badRequest("A workspace needs at least " + MIN_MEMBERS
                + " different members (WRITER, REVIEWER and PRODUCER); got " + roles.size());
        }
        java.util.Set<WorkspaceRole> missing = java.util.EnumSet.copyOf(PRODUCTION_ROLES);
        missing.removeAll(roles);
        if (!missing.isEmpty()) {
            throw ApiException.badRequest("A workspace needs at least one WRITER, REVIEWER and PRODUCER; missing "
                + missing);
        }
    }

    private static WorkspaceRole productionRole(WorkspaceRole role) {
        if (role == null) throw ApiException.badRequest("Every member needs a role");
        if (!PRODUCTION_ROLES.contains(role)) {
            throw ApiException.badRequest("A workspace role must be WRITER, REVIEWER or PRODUCER, not " + role);
        }
        return role;
    }

    private User activeUser(String userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("User", userId));
        if (user.getStatus() != User.UserStatus.ACTIVE) {
            throw ApiException.badRequest("User " + user.getFullName() + " is not active and cannot join a workspace");
        }
        return user;
    }

    private boolean isAdmin(String userId) {
        return userId != null && userRepository.findById(userId)
            .map(user -> user.getSystemRole() == SystemRole.ADMIN).orElse(false);
    }

    /**
     * Refuses a change that would leave a production role, covered by an active member now,
     * without one (master update plan D10). A workspace that already lacks a role, from before
     * this rule, can still be changed so it can be completed.
     */
    private void requireCoverageKept(String workspaceId, WorkspaceMember changed, WorkspaceRole newRole,
                                     MemberStatus newStatus, boolean removed) {
        java.util.Set<WorkspaceRole> before = java.util.EnumSet.noneOf(WorkspaceRole.class);
        java.util.Set<WorkspaceRole> after = java.util.EnumSet.noneOf(WorkspaceRole.class);
        for (WorkspaceMember seat : memberRepository.findWithUserByWorkspaceId(workspaceId)) {
            if (seat.getStatus() == MemberStatus.ACTIVE) before.add(seat.getRole());
            boolean isChanged = seat.getId().equals(changed.getId());
            if (isChanged && removed) continue;
            if ((isChanged ? newStatus : seat.getStatus()) == MemberStatus.ACTIVE) {
                after.add(isChanged ? newRole : seat.getRole());
            }
        }
        before.retainAll(PRODUCTION_ROLES);
        before.removeAll(after);
        if (!before.isEmpty()) {
            throw ApiException.badRequest("This change would leave the workspace without an active "
                + before + "; give that role to another member first");
        }
    }

    @Transactional
    public WorkspaceResponse update(String id, WorkspaceRequest request) {
        Workspace workspace = lockOrThrow(id);
        requireNotArchived(workspace);
        workspace.setName(request.name());
        workspace.setDepartment(request.department());
        return toResponse(workspaceRepository.save(workspace));
    }

    // ------------------------------------------------------------- lifecycle (BR-NEW-D)

    private static final org.slf4j.Logger AUDIT = org.slf4j.LoggerFactory.getLogger("stemotion.audit");

    /**
     * A workspace is never deleted; an administrator (controller) moves it between ACTIVE, INACTIVE
     * and ARCHIVED. Allowed: ACTIVE to INACTIVE and back, ACTIVE or INACTIVE to ARCHIVED, ARCHIVED
     * back to ACTIVE. A reason is required for every change except INACTIVE back to ACTIVE. A
     * workspace with a render running cannot be paused or archived (the result would land in a
     * read-only workspace). Only the workspace row is locked: every write holds FOR SHARE on it from
     * its check to its commit (WorkspaceGuard), so this waits for the writes already under way, up to
     * 5 s (then 409 PROJECT_BUSY), and writes that come later see the new status. A render being
     * started therefore either finishes first (and is found running here) or sees the new status.
     */
    @Transactional
    public WorkspaceResponse changeStatus(String id, ChangeWorkspaceStatusRequest request, String actorId) {
        projectRepository.setLocalLockTimeout("5s");
        Workspace workspace = lockOrThrow(id);
        WorkspaceStatus from = workspace.getStatus();
        WorkspaceStatus to = request.status();
        if (!allowed(from, to)) {
            throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "WORKSPACE_TRANSITION_NOT_ALLOWED",
                "A workspace cannot go from " + from + " to " + to
                    + "; allowed: ACTIVE <-> INACTIVE, ACTIVE/INACTIVE -> ARCHIVED, ARCHIVED -> ACTIVE");
        }
        String reason = request.reason() == null || request.reason().isBlank() ? null : request.reason().trim();
        boolean reasonNeeded = !(from == WorkspaceStatus.INACTIVE && to == WorkspaceStatus.ACTIVE);
        if (reasonNeeded && reason == null) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "WORKSPACE_STATUS_REASON_REQUIRED",
                "Changing a workspace from " + from + " to " + to + " needs a reason");
        }
        if (to != WorkspaceStatus.ACTIVE
                && projectRepository.countByWorkspaceIdAndVideoStatus(id, com.stemotion.core.enums.StemEnums.VideoStatus.RENDERING) > 0) {
            throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "WORKSPACE_RENDER_RUNNING",
                "A render is running in this workspace; wait for it or cancel it before making the workspace " + to);
        }
        workspace.setStatus(to);
        workspace.setStatusReason(reason);
        workspace.setStatusChangedBy(actorId);
        workspace.setStatusChangedAt(java.time.LocalDateTime.now());
        Workspace saved = workspaceRepository.save(workspace);
        AUDIT.info("workspace-status workspace={} from={} to={} by={} reason={}", id, from, to, actorId, reason);
        return toResponse(saved);
    }

    private static boolean allowed(WorkspaceStatus from, WorkspaceStatus to) {
        return switch (from) {
            case ACTIVE -> to == WorkspaceStatus.INACTIVE || to == WorkspaceStatus.ARCHIVED;
            case INACTIVE -> to == WorkspaceStatus.ACTIVE || to == WorkspaceStatus.ARCHIVED;
            case ARCHIVED -> to == WorkspaceStatus.ACTIVE;
        };
    }

    /**
     * The workspace a new project goes into, checked writable under FOR SHARE: creating a project
     * waits for a status change in progress and then sees its outcome, without serialising the
     * project creations of a workspace against each other.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Workspace lockWritable(String id) {
        String status = projectRepository.lockWorkspaceStatus(id).orElseThrow(() -> ApiException.notFound("Workspace", id));
        WorkspaceGuard.requireWritable(id, status);
        return getOrThrow(id);
    }

    /** Seats of an ARCHIVED workspace are frozen; an INACTIVE one may still be prepared for reopening. */
    private static void requireNotArchived(Workspace workspace) {
        if (workspace.getStatus() == WorkspaceStatus.ARCHIVED) WorkspaceGuard.requireWritable(workspace);
    }

    // ------------------------------------------------------------- membership

    @Transactional(readOnly = true)
    public List<MemberResponse> findMembers(String workspaceId) {
        getOrThrow(workspaceId);
        var members = memberRepository.findWithUserByWorkspaceId(workspaceId);
        userRepository.hydrateProfiles(members.stream().map(WorkspaceMember::getUser).toList());
        return members
            .stream()
            .map(MemberResponse::from)
            .toList();
    }

    /** The workspace row, locked, for a change of its seats; refused once it is ARCHIVED. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Workspace lockForSeats(String workspaceId) {
        Workspace workspace = lockOrThrow(workspaceId);
        requireNotArchived(workspace);
        return workspace;
    }

    /**
     * Opens the workspace of an approved application, with nobody seated yet: the caller seats its
     * people in the same transaction, those without an account when they first sign in.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Workspace open(String name, String department, String adminId) {
        User creator = userRepository.findById(adminId).orElseThrow(() -> ApiException.notFound("User", adminId));
        Workspace workspace = workspaceRepository.saveAndFlush(Workspace.builder()
            .name(name).department(department).createdBy(creator).build());
        if (stem != null) stem.onWorkspaceCreated(workspace.getId());
        return workspace;
    }

    /**
     * Gives a person the seat kept for them. False when it cannot be given now (ARCHIVED workspace,
     * or they acted there in another role, BR-NEW-A); it never throws, because it runs inside their
     * sign-in. They lead only if the workspace has no Leader who can act by then.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public boolean seatWaiting(String workspaceId, User user, WorkspaceRole role, boolean leader) {
        Workspace workspace = workspaceRepository.lockById(workspaceId).orElse(null);
        if (workspace == null || workspace.getStatus() == WorkspaceStatus.ARCHIVED) return false;
        if (memberRepository.existsByWorkspaceIdAndUserId(workspaceId, user.getId())) return true;
        if (!roleHistoryAllows(memberRepository.findActivityRoles(user.getId(), workspaceId), role)) return false;
        boolean leads = leader && workingLeader(workspaceId).isEmpty();
        WorkspaceMember member = memberRepository.save(WorkspaceMember.builder()
            .workspace(workspace).user(user).role(role).isLeader(leads).status(MemberStatus.ACTIVE).build());
        if (leads) demoteOtherLeaders(workspaceId, member.getId());
        return true;
    }

    /** The Leader who can act: seat ACTIVE and account not locked. */
    private java.util.Optional<WorkspaceMember> workingLeader(String workspaceId) {
        return memberRepository.findWithUserByWorkspaceId(workspaceId).stream()
            .filter(seat -> seat.isLeader() && seat.getStatus() == MemberStatus.ACTIVE
                && seat.getUser().getStatus() == User.UserStatus.ACTIVE)
            .findFirst();
    }

    /**
     * Seats an existing account. Removing and adding someone again is how a role given by mistake is
     * corrected, but only before that person has acted in the workspace:
     * once they have, they come back with the role they acted with or not at all (BR-NEW-A).
     */
    @Transactional
    public MemberResponse addMember(String workspaceId, AddMemberRequest request) {
        Workspace workspace = lockForSeats(workspaceId);
        WorkspaceRole memberRole = productionRole(request.role());
        User user = activeUser(request.userId());

        if (memberRepository.existsByWorkspaceIdAndUserId(workspaceId, user.getId())) {
            throw ApiException.conflict("This user is already a member of this workspace");
        }
        requireRoleHistoryKept(workspaceId, user, memberRole);

        boolean appointLeader = Boolean.TRUE.equals(request.leader());
        WorkspaceMember member = memberRepository.save(WorkspaceMember.builder()
            .workspace(workspace)
            .user(user)
            .role(memberRole)
            .isLeader(appointLeader)
            .status(MemberStatus.ACTIVE)
            .build());
        if (appointLeader) demoteOtherLeaders(workspaceId, member.getId());

        return MemberResponse.from(member);
    }

    /**
     * Status and the Leader designation: the workspace's Leader; an administrator may only appoint a
     * Leader, and only when the workspace has none who can act. The role is fixed (BR-NEW-A):
     * sending a different one is refused for everybody with 409 ROLE_LOCKED. Fields sent unchanged
     * are not a change, so a client may send the whole member back.
     */
    @Transactional
    public MemberResponse updateMember(String workspaceId, String memberId, UpdateMemberRequest request,
                                       String actorId) {
        requireNotArchived(lockOrThrow(workspaceId));
        WorkspaceMember member = memberOrThrow(workspaceId, memberId);

        if (request.role() != null && request.role() != member.getRole()) {
            throw roleLocked("A member keeps the role given when they joined the workspace ("
                + member.getRole() + "); remove and add them again only if they have not acted yet");
        }
        boolean statusChange = request.status() != null && request.status() != member.getStatus();
        boolean leaderChange = request.leader() != null && request.leader() != member.isLeader();
        if (statusChange || leaderChange) {
            requireMayManage(workspaceId, actorId, !statusChange && Boolean.TRUE.equals(request.leader()));
        }
        WorkspaceRole newRole = member.getRole();
        MemberStatus newStatus = request.status() != null ? request.status() : member.getStatus();
        boolean isAppointingLeader = !member.isLeader() && Boolean.TRUE.equals(request.leader());
        if (isAppointingLeader && newStatus != MemberStatus.ACTIVE) {
            throw ApiException.badRequest("Only an active member can be the Leader of the workspace");
        }

        boolean isDemotingLeader = member.isLeader() && Boolean.FALSE.equals(request.leader());
        boolean isDeactivatingLeader = member.isLeader() && request.status() == MemberStatus.INACTIVE;

        if ((isDemotingLeader || isDeactivatingLeader) && member.getStatus() == MemberStatus.ACTIVE) {
            long activeLeaders = memberRepository.countByWorkspaceIdAndIsLeaderTrueAndStatus(workspaceId, MemberStatus.ACTIVE);
            if (activeLeaders <= 1) {
                throw ApiException.badRequest("Cannot remove or deactivate the last active leader of the workspace");
            }
        }

        requireCoverageKept(workspaceId, member, newRole,
            request.status() != null ? request.status() : member.getStatus(), false);

        if (request.status() != null) {
            member.setStatus(request.status());
        }
        if (request.leader() != null) {
            member.setLeader(request.leader());
        }

        WorkspaceMember saved = memberRepository.save(member);
        // One Leader per workspace: appointing a member transfers the designation (no second Leader).
        if (isAppointingLeader) demoteOtherLeaders(workspaceId, saved.getId());
        return MemberResponse.from(saved);
    }

    private void requireMayManage(String workspaceId, String actorId, boolean onlyAppointsLeader) {
        java.util.Optional<WorkspaceMember> leader = workingLeader(workspaceId);
        if (leader.filter(seat -> seat.getUser().getId().equals(actorId)).isPresent()) return;
        if (onlyAppointsLeader && leader.isEmpty() && isAdmin(actorId)) return;
        throw new ApiException(org.springframework.http.HttpStatus.FORBIDDEN, "LEADER_MANAGES_MEMBERS",
            "Trưởng nhóm quản lý thành viên của tổ. Quản trị viên chỉ chỉ định trưởng nhóm khi tổ không còn trưởng nhóm hoạt động.");
    }

    /** Takes the Leader designation from every other member, so the workspace keeps exactly one. */
    private void demoteOtherLeaders(String workspaceId, String keptMemberId) {
        for (WorkspaceMember other : memberRepository.findWithUserByWorkspaceId(workspaceId)) {
            if (other.isLeader() && !other.getId().equals(keptMemberId)) {
                other.setLeader(false);
                memberRepository.save(other);
            }
        }
    }

    /** The workspace's Leader only (controller). */
    @Transactional
    public void removeMember(String workspaceId, String memberId) {
        requireNotArchived(lockOrThrow(workspaceId));
        WorkspaceMember member = memberOrThrow(workspaceId, memberId);
        if (member.isLeader() && member.getStatus() == MemberStatus.ACTIVE) {
            long activeLeaders = memberRepository.countByWorkspaceIdAndIsLeaderTrueAndStatus(workspaceId, MemberStatus.ACTIVE);
            if (activeLeaders <= 1) {
                throw ApiException.badRequest("Cannot delete the last active leader of the workspace");
            }
        }
        requireCoverageKept(workspaceId, member, member.getRole(), member.getStatus(), true);
        memberRepository.delete(member);
    }

    /** 409 ROLE_LOCKED: a role, in a workspace or a project, never changes (BR-NEW-A). */
    public static ApiException roleLocked(String message) {
        return new ApiException(org.springframework.http.HttpStatus.CONFLICT, "ROLE_LOCKED", message);
    }

    /**
     * Refuses to seat someone with a role other than the one they already acted with in this
     * workspace. Activity that names no role cannot show the role is the same, so it also refuses.
     */
    private void requireRoleHistoryKept(String workspaceId, User user, WorkspaceRole role) {
        List<String> acted = memberRepository.findActivityRoles(user.getId(), workspaceId);
        if (roleHistoryAllows(acted, role)) return;
        java.util.Set<String> known = new java.util.TreeSet<>(acted);
        known.remove("UNKNOWN");
        java.util.Map<String, Object> details = new java.util.LinkedHashMap<>();
        details.put("userId", user.getId());
        details.put("requestedRole", role.name());
        details.put("actedAs", known);
        throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "ROLE_HISTORY_CONFLICT",
            known.isEmpty()
                ? user.getFullName() + " already has activity in this workspace whose role cannot be confirmed; "
                    + "they cannot be added with a role"
                : user.getFullName() + " already acted in this workspace as " + known
                    + "; they can only be added back with that role",
            details);
    }

    private static boolean roleHistoryAllows(List<String> acted, WorkspaceRole role) {
        java.util.Set<String> known = new java.util.HashSet<>(acted);
        known.remove("UNKNOWN");
        return acted.isEmpty() || known.equals(java.util.Set.of(role.name()));
    }

    private Workspace lockOrThrow(String id) {
        return workspaceRepository.lockById(id).orElseThrow(() -> ApiException.notFound("Workspace", id));
    }

    @Transactional(readOnly = true)
    public Workspace getOrThrow(String id) {
        return workspaceRepository.findById(id)
            .orElseThrow(() -> ApiException.notFound("Workspace", id));
    }

    private WorkspaceMember memberOrThrow(String workspaceId, String memberId) {
        WorkspaceMember member = memberRepository.findById(memberId)
            .orElseThrow(() -> ApiException.notFound("WorkspaceMember", memberId));
        if (!member.getWorkspace().getId().equals(workspaceId)) {
            throw ApiException.badRequest("Member " + memberId + " is not part of workspace " + workspaceId);
        }
        return member;
    }

    private WorkspaceResponse toResponse(Workspace workspace) {
        return new WorkspaceResponse(
            workspace.getId(),
            workspace.getName(),
            workspace.getDepartment(),
            memberRepository.countByWorkspaceId(workspace.getId()),
            projectRepository.countByWorkspaceId(workspace.getId()),
            null,
            null,
            workspace.getStatus(),
            workspace.getStatusReason(),
            workspace.getStatusChangedAt()
        );
    }
}
