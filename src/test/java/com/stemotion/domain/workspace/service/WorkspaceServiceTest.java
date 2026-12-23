package com.stemotion.domain.workspace.service;

import com.stemotion.domain.auth.entity.SystemRole;

import com.stemotion.domain.workspace.entity.WorkspaceRole;

import com.stemotion.core.enums.StemEnums.MemberStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.repository.UserRepository;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.UpdateMemberRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceResponse;
import com.stemotion.domain.workspace.entity.Workspace;
import com.stemotion.domain.workspace.entity.WorkspaceMember;
import com.stemotion.domain.workspace.repository.WorkspaceMemberRepository;
import com.stemotion.domain.workspace.repository.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

class WorkspaceServiceTest {

    final WorkspaceRepository workspaces = mock(WorkspaceRepository.class);
    final WorkspaceMemberRepository members = mock(WorkspaceMemberRepository.class);
    final ClipProjectRepository projects = mock(ClipProjectRepository.class);
    final UserRepository users = mock(UserRepository.class);

    final WorkspaceService service = new WorkspaceService(workspaces, members, projects, users);

    User admin;
    User leader;
    User teacher;
    User reviewer;
    User producer;
    Workspace workspace;

    @BeforeEach
    void setup() {
        admin = User.builder().fullName("Admin").email("admin@test.invalid").systemRole(SystemRole.ADMIN).status(User.UserStatus.ACTIVE).build();
        admin.setId("admin-id");

        leader = User.builder().fullName("Leader").email("leader@test.invalid").systemRole(SystemRole.USER).status(User.UserStatus.ACTIVE).build();
        leader.setId("leader-id");

        teacher = User.builder().fullName("Teacher").email("teacher@test.invalid").systemRole(SystemRole.USER).status(User.UserStatus.ACTIVE).build();
        teacher.setId("teacher-id");

        reviewer = User.builder().fullName("Reviewer").email("reviewer@test.invalid").systemRole(SystemRole.USER).status(User.UserStatus.ACTIVE).build();
        reviewer.setId("reviewer-id");
        producer = User.builder().fullName("Producer").email("producer@test.invalid").systemRole(SystemRole.USER).status(User.UserStatus.ACTIVE).build();
        producer.setId("producer-id");

        workspace = Workspace.builder().name("Math Department").department("Math").createdBy(admin).build();
        workspace.setId("ws-1");

        when(workspaces.findById("ws-1")).thenReturn(Optional.of(workspace));
        when(workspaces.lockById("ws-1")).thenReturn(Optional.of(workspace));
        org.mockito.stubbing.Answer<Workspace> saved = inv -> {
            Workspace w = inv.getArgument(0);
            if (w.getId() == null) w.setId("ws-1");
            return w;
        };
        when(workspaces.save(any(Workspace.class))).thenAnswer(saved);
        when(workspaces.saveAndFlush(any(Workspace.class))).thenAnswer(saved);

        when(users.findById("admin-id")).thenReturn(Optional.of(admin));
        when(users.findById("leader-id")).thenReturn(Optional.of(leader));
        when(users.findById("teacher-id")).thenReturn(Optional.of(teacher));
        when(users.findById("reviewer-id")).thenReturn(Optional.of(reviewer));
        when(users.findById("producer-id")).thenReturn(Optional.of(producer));

        when(members.save(any(WorkspaceMember.class))).thenAnswer(inv -> {
            WorkspaceMember m = inv.getArgument(0);
            if (m.getId() == null) m.setId("mem-id");
            return m;
        });
    }

    static AddMemberRequest seat(String userId, WorkspaceRole role) {
        return new AddMemberRequest(userId, role, false);
    }

    WorkspaceRequest team(AddMemberRequest... others) {
        return new WorkspaceRequest("Math Department", "Math", "leader-id", WorkspaceRole.WRITER, List.of(others));
    }

    @Test
    void createWorkspaceSeatsTheWholeTeamAsActive() {
        WorkspaceResponse res = service.create(team(seat("reviewer-id", WorkspaceRole.REVIEWER),
            seat("producer-id", WorkspaceRole.PRODUCER)), "admin-id");

        assertThat(res.id()).isEqualTo("ws-1");
        var captor = org.mockito.ArgumentCaptor.forClass(WorkspaceMember.class);
        verify(members, times(3)).save(captor.capture());
        var seats = captor.getAllValues();
        assertThat(seats).extracting(WorkspaceMember::getUser).containsExactly(leader, reviewer, producer);
        assertThat(seats).extracting(WorkspaceMember::getRole)
            .containsExactly(WorkspaceRole.WRITER, WorkspaceRole.REVIEWER, WorkspaceRole.PRODUCER);
        assertThat(seats).extracting(WorkspaceMember::isLeader).containsExactly(true, false, false);
        assertThat(seats).allMatch(m -> m.getStatus() == MemberStatus.ACTIVE);
    }

    @Test
    void createRefusesATeamThatIsNotThreePeopleCoveringEveryRole() {
        assertThatThrownBy(() -> service.create(team(seat("reviewer-id", WorkspaceRole.REVIEWER)), "admin-id"))
            .isInstanceOf(ApiException.class).hasMessageContaining("at least 3");
        assertThatThrownBy(() -> service.create(team(seat("reviewer-id", WorkspaceRole.REVIEWER),
            seat("teacher-id", WorkspaceRole.WRITER)), "admin-id"))
            .isInstanceOf(ApiException.class).hasMessageContaining("missing [PRODUCER]");
        assertThatThrownBy(() -> service.create(team(seat("reviewer-id", WorkspaceRole.REVIEWER),
            seat("leader-id", WorkspaceRole.PRODUCER)), "admin-id"))
            .isInstanceOf(ApiException.class).hasMessageContaining("more than once");

        producer.setStatus(User.UserStatus.INACTIVE);
        assertThatThrownBy(() -> service.create(team(seat("reviewer-id", WorkspaceRole.REVIEWER),
            seat("producer-id", WorkspaceRole.PRODUCER)), "admin-id"))
            .isInstanceOf(ApiException.class).hasMessageContaining("not active");
        // Nothing is written for a refused team.
        verify(workspaces, never()).save(any());
        verify(members, never()).save(any());
    }

    @Test
    void addMemberRefusesTheAdminRoleInsteadOfTurningItIntoWriter() {
        assertThatThrownBy(() -> WorkspaceRole.valueOf("ADMIN"))
            .isInstanceOf(IllegalArgumentException.class);
        verify(members, never()).save(any());
    }

    WorkspaceMember seatOf(String id, User user, WorkspaceRole role, boolean isLeader) {
        WorkspaceMember m = WorkspaceMember.builder().workspace(workspace).user(user).role(role)
            .isLeader(isLeader).status(MemberStatus.ACTIVE).build();
        m.setId(id);
        when(members.findById(id)).thenReturn(Optional.of(m));
        return m;
    }

    /** A covered workspace: leader WRITER, a REVIEWER and a PRODUCER, optionally a second writer. */
    List<WorkspaceMember> coveredTeam(boolean secondWriter) {
        var list = new java.util.ArrayList<>(List.of(
            seatOf("s-leader", leader, WorkspaceRole.WRITER, true),
            seatOf("s-reviewer", reviewer, WorkspaceRole.REVIEWER, false),
            seatOf("s-producer", producer, WorkspaceRole.PRODUCER, false)));
        if (secondWriter) list.add(seatOf("s-teacher", teacher, WorkspaceRole.WRITER, false));
        when(members.findWithUserByWorkspaceId("ws-1")).thenReturn(list);
        when(members.countByWorkspaceIdAndIsLeaderTrueAndStatus("ws-1", MemberStatus.ACTIVE)).thenReturn(1L);
        return list;
    }

    /** BR-NEW-A (replaces the old "a leader assigns roles", TC-120): nobody changes a role. */
    @Test
    void nobodyChangesARoleAndOnlyTheLeaderChangesStatusOrLeadership() {
        coveredTeam(true);
        assertThatThrownBy(() -> service.updateMember("ws-1", "s-teacher",
            new UpdateMemberRequest(WorkspaceRole.PRODUCER, null, null), "leader-id"))
            .isInstanceOf(ApiException.class).extracting("code").isEqualTo("ROLE_LOCKED");
        assertThatThrownBy(() -> service.updateMember("ws-1", "s-teacher",
            new UpdateMemberRequest(WorkspaceRole.REVIEWER, null, null), "admin-id"))
            .isInstanceOf(ApiException.class).extracting("code").isEqualTo("ROLE_LOCKED");
        verify(members, never()).save(any());
        // Sending the member back unchanged (same role, status and flag) is not a change.
        var same = service.updateMember("ws-1", "s-teacher",
            new UpdateMemberRequest(WorkspaceRole.WRITER, MemberStatus.ACTIVE, false), "leader-id");
        assertThat(same.role()).isEqualTo(WorkspaceRole.WRITER);

        // Neither an ordinary member nor an administrator manages the members of a group that has a Leader.
        for (String actor : List.of("reviewer-id", "admin-id")) {
            assertThatThrownBy(() -> service.updateMember("ws-1", "s-teacher",
                new UpdateMemberRequest(null, MemberStatus.INACTIVE, null), actor))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("LEADER_MANAGES_MEMBERS");
            assertThatThrownBy(() -> service.updateMember("ws-1", "s-teacher",
                new UpdateMemberRequest(null, null, true), actor))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("LEADER_MANAGES_MEMBERS");
        }
        verify(members, times(1)).save(any());   // only the unchanged member sent back above

        var deactivated = service.updateMember("ws-1", "s-teacher", new UpdateMemberRequest(null, MemberStatus.INACTIVE, null), "leader-id");
        assertThat(deactivated.status()).isEqualTo(MemberStatus.INACTIVE);
    }

    @Test
    void noChangeMayLeaveACoveredRoleWithoutAnActiveMember() {
        coveredTeam(false);
        assertThatThrownBy(() -> service.removeMember("ws-1", "s-reviewer"))
            .isInstanceOf(ApiException.class).hasMessageContaining("without an active [REVIEWER]");
        assertThatThrownBy(() -> service.updateMember("ws-1", "s-producer",
            new UpdateMemberRequest(null, MemberStatus.INACTIVE, null), "leader-id"))
            .isInstanceOf(ApiException.class).hasMessageContaining("[PRODUCER]");
        verify(members, never()).delete(any());
        verify(members, never()).save(any());
    }

    @Test
    void aSecondMemberOfARoleCanLeaveAndAnIncompleteLegacyWorkspaceCanStillBeChanged() {
        coveredTeam(true);
        service.removeMember("ws-1", "s-teacher");
        verify(members).delete(argThat(m -> m.getId().equals("s-teacher")));

        // A workspace from before the rule, two writers and nobody else: the roles it never had do not
        // block a change, so it can be completed.
        WorkspaceMember first = seatOf("s-first", leader, WorkspaceRole.WRITER, true);
        WorkspaceMember second = seatOf("s-second", teacher, WorkspaceRole.WRITER, false);
        when(members.findWithUserByWorkspaceId("ws-1")).thenReturn(List.of(first, second));
        var res = service.updateMember("ws-1", "s-second", new UpdateMemberRequest(null, MemberStatus.INACTIVE, null), "leader-id");
        assertThat(res.status()).isEqualTo(MemberStatus.INACTIVE);
        assertThat(res.role()).isEqualTo(WorkspaceRole.WRITER);
    }

    @Test
    void theLeaderHandsOverAndTheNewLeaderManagesWithTheRoleSentBack() {
        List<WorkspaceMember> team = coveredTeam(true);
        var leaderNow = service.updateMember("ws-1", "s-teacher", new UpdateMemberRequest(WorkspaceRole.WRITER, null, true), "leader-id");
        assertThat(leaderNow.isLeader()).isTrue();
        assertThat(leaderNow.role()).isEqualTo(WorkspaceRole.WRITER);
        // The former Leader is no longer one: the designation moved (one Leader per workspace).
        assertThat(team.get(0).isLeader()).isFalse();

        // The former Leader manages nobody any more; the new one can switch them off.
        assertThatThrownBy(() -> service.updateMember("ws-1", "s-reviewer",
            new UpdateMemberRequest(null, null, true), "leader-id"))
            .isInstanceOf(ApiException.class).extracting("code").isEqualTo("LEADER_MANAGES_MEMBERS");
        var inactive = service.updateMember("ws-1", "s-leader", new UpdateMemberRequest(WorkspaceRole.WRITER, MemberStatus.INACTIVE, false), "teacher-id");
        assertThat(inactive.status()).isEqualTo(MemberStatus.INACTIVE);
        assertThat(inactive.role()).isEqualTo(WorkspaceRole.WRITER);
    }

    /** One Leader per workspace: appointing transfers the designation, in one transaction. */
    @Test
    void appointingALeaderTransfersTheDesignationAndNeverLeavesTwo() {
        List<WorkspaceMember> team = coveredTeam(true);
        service.updateMember("ws-1", "s-reviewer", new UpdateMemberRequest(null, null, true), "leader-id");
        assertThat(team).filteredOn(WorkspaceMember::isLeader).extracting(WorkspaceMember::getId).containsExactly("s-reviewer");

        // The client may still send the old "demote the previous Leader" call: it is now a no-op.
        var former = service.updateMember("ws-1", "s-leader", new UpdateMemberRequest(null, null, false), "reviewer-id");
        assertThat(former.isLeader()).isFalse();
        assertThat(team).filteredOn(WorkspaceMember::isLeader).hasSize(1);
    }

    /** The administrator's only power over seats: a workspace whose Leader cannot act gets a new one. */
    @Test
    void anAdministratorAppointsALeaderOnlyWhenNoneCanAct() {
        List<WorkspaceMember> team = coveredTeam(true);
        leader.setStatus(User.UserStatus.INACTIVE);   // the account was locked
        // Still nothing else: no switching off, not even together with the appointment.
        assertThatThrownBy(() -> service.updateMember("ws-1", "s-teacher",
            new UpdateMemberRequest(null, MemberStatus.INACTIVE, null), "admin-id"))
            .isInstanceOf(ApiException.class).extracting("code").isEqualTo("LEADER_MANAGES_MEMBERS");
        assertThatThrownBy(() -> service.updateMember("ws-1", "s-teacher",
            new UpdateMemberRequest(null, null, true), "reviewer-id"))
            .isInstanceOf(ApiException.class).extracting("code").isEqualTo("LEADER_MANAGES_MEMBERS");

        service.updateMember("ws-1", "s-teacher", new UpdateMemberRequest(null, null, true), "admin-id");
        assertThat(team).filteredOn(WorkspaceMember::isLeader).extracting(WorkspaceMember::getId).containsExactly("s-teacher");
        // Now there is a Leader, and the administrator steps back.
        assertThatThrownBy(() -> service.updateMember("ws-1", "s-reviewer",
            new UpdateMemberRequest(null, null, true), "admin-id"))
            .isInstanceOf(ApiException.class).extracting("code").isEqualTo("LEADER_MANAGES_MEMBERS");
    }

    @Test
    void anInactiveMemberCannotBeAppointedLeader() {
        List<WorkspaceMember> team = coveredTeam(true);
        team.get(3).setStatus(MemberStatus.INACTIVE);
        assertThatThrownBy(() -> service.updateMember("ws-1", "s-teacher", new UpdateMemberRequest(null, null, true), "leader-id"))
            .isInstanceOf(ApiException.class).hasMessageContaining("Only an active member can be the Leader");
        assertThat(team.get(0).isLeader()).isTrue();
    }

    @Test
    void addingAMemberAsLeaderTransfersTheDesignation() {
        List<WorkspaceMember> team = coveredTeam(false);
        when(members.existsByWorkspaceIdAndUserId("ws-1", "teacher-id")).thenReturn(false);
        var added = service.addMember("ws-1", new AddMemberRequest("teacher-id", WorkspaceRole.WRITER, true));
        assertThat(added.isLeader()).isTrue();
        assertThat(team.get(0).isLeader()).isFalse();
    }

    @Test
    void aNewWorkspaceHasOnlyTheLeaderGivenByLeaderUserId() {
        assertThatThrownBy(() -> service.create(team(new AddMemberRequest("reviewer-id", WorkspaceRole.REVIEWER, true),
            seat("producer-id", WorkspaceRole.PRODUCER)), "admin-id"))
            .isInstanceOf(ApiException.class).hasMessageContaining("exactly one Leader");
        verify(workspaces, never()).save(any());
    }

    /** Removing and adding back corrects a wrong role only before the person has acted (BR-NEW-A). */
    @Test
    void addingBackSomeoneWhoActedNeedsTheRoleTheyActedWith() {
        when(members.findActivityRoles("teacher-id", "ws-1")).thenReturn(List.of("WRITER", "UNKNOWN"));
        assertThatThrownBy(() -> service.addMember("ws-1", new AddMemberRequest("teacher-id", WorkspaceRole.REVIEWER, false)))
            .isInstanceOf(ApiException.class).extracting("code").isEqualTo("ROLE_HISTORY_CONFLICT");
        verify(members, never()).save(any());
        assertThat(service.addMember("ws-1", new AddMemberRequest("teacher-id", WorkspaceRole.WRITER, false)).role())
            .isEqualTo(WorkspaceRole.WRITER);

        // Activity that shows no role cannot prove the role is the same.
        when(members.findActivityRoles("producer-id", "ws-1")).thenReturn(List.of("UNKNOWN"));
        assertThatThrownBy(() -> service.addMember("ws-1", new AddMemberRequest("producer-id", WorkspaceRole.PRODUCER, false)))
            .isInstanceOf(ApiException.class).extracting("code").isEqualTo("ROLE_HISTORY_CONFLICT");
        // Somebody who acted in two roles comes back in neither.
        when(members.findActivityRoles("reviewer-id", "ws-1")).thenReturn(List.of("WRITER", "REVIEWER"));
        assertThatThrownBy(() -> service.addMember("ws-1", new AddMemberRequest("reviewer-id", WorkspaceRole.REVIEWER, false)))
            .isInstanceOf(ApiException.class).extracting("code").isEqualTo("ROLE_HISTORY_CONFLICT");
    }

    @Test
    void addMemberDirectlyCreatesActiveMember() {
        when(members.existsByWorkspaceIdAndUserId("ws-1", "teacher-id")).thenReturn(false);

        var req = new AddMemberRequest("teacher-id", WorkspaceRole.REVIEWER, false);
        var res = service.addMember("ws-1", req);

        assertThat(res.userId()).isEqualTo("teacher-id");
        assertThat(res.role()).isEqualTo(WorkspaceRole.REVIEWER);
        assertThat(res.isLeader()).isFalse();
        assertThat(res.status()).isEqualTo(MemberStatus.ACTIVE);
    }

    @Test
    void addExistingMemberThrowsConflict() {
        when(members.existsByWorkspaceIdAndUserId("ws-1", "teacher-id")).thenReturn(true);

        var req = new AddMemberRequest("teacher-id", WorkspaceRole.WRITER, false);
        assertThatThrownBy(() -> service.addMember("ws-1", req))
            .isInstanceOf(ApiException.class)
            .hasMessageContaining("already a member");
    }

    @Test
    void removeLastActiveLeaderThrowsBadRequest() {
        WorkspaceMember leaderSeat = WorkspaceMember.builder()
            .workspace(workspace)
            .user(leader)
            .role(WorkspaceRole.WRITER)
            .isLeader(true)
            .status(MemberStatus.ACTIVE)
            .build();
        leaderSeat.setId("leader-seat-id");

        when(members.findById("leader-seat-id")).thenReturn(Optional.of(leaderSeat));
        when(members.countByWorkspaceIdAndIsLeaderTrueAndStatus("ws-1", MemberStatus.ACTIVE)).thenReturn(1L);

        assertThatThrownBy(() -> service.removeMember("ws-1", "leader-seat-id"))
            .isInstanceOf(ApiException.class)
            .hasMessageContaining("last active leader");
    }

    @Test
    void demoteLastActiveLeaderThrowsBadRequest() {
        WorkspaceMember leaderSeat = WorkspaceMember.builder()
            .workspace(workspace)
            .user(leader)
            .role(WorkspaceRole.WRITER)
            .isLeader(true)
            .status(MemberStatus.ACTIVE)
            .build();
        leaderSeat.setId("leader-seat-id");

        when(members.findById("leader-seat-id")).thenReturn(Optional.of(leaderSeat));
        when(members.findWithUserByWorkspaceId("ws-1")).thenReturn(List.of(leaderSeat));
        when(members.countByWorkspaceIdAndIsLeaderTrueAndStatus("ws-1", MemberStatus.ACTIVE)).thenReturn(1L);

        var req = new UpdateMemberRequest(null, null, false);
        assertThatThrownBy(() -> service.updateMember("ws-1", "leader-seat-id", req, "leader-id"))
            .isInstanceOf(ApiException.class)
            .hasMessageContaining("last active leader");
    }

    @Test
    void anAdministratorListsEveryWorkspaceAndOthersOnlyTheirOwn() {
        Workspace other = Workspace.builder().name("Physics Department").department("Physics").createdBy(admin).build();
        other.setId("ws-2");
        when(workspaces.findAllByOrderByNameAsc()).thenReturn(List.of(workspace, other));
        WorkspaceMember seat = WorkspaceMember.builder().workspace(workspace).user(teacher)
            .role(WorkspaceRole.WRITER).status(MemberStatus.ACTIVE).build();
        when(members.findWithWorkspaceByUserId("teacher-id")).thenReturn(List.of(seat));
        when(members.findWithWorkspaceByUserId("admin-id")).thenReturn(List.of());
        when(members.countByWorkspaceIds(org.mockito.ArgumentMatchers.anyCollection()))
            .thenReturn(List.<Object[]>of(new Object[] {"ws-1", 3L}));
        when(projects.countByWorkspaceIds(org.mockito.ArgumentMatchers.anyCollection()))
            .thenReturn(List.<Object[]>of(new Object[] {"ws-2", 5L}));

        var visible = service.findVisible("admin-id");
        assertThat(visible).extracting(WorkspaceResponse::id).containsExactly("ws-1", "ws-2");
        assertThat(visible).extracting(WorkspaceResponse::membersCount).containsExactly(3L, 0L);
        assertThat(visible).extracting(WorkspaceResponse::activeProjects).containsExactly(0L, 5L);
        var mine = service.findVisible("teacher-id");
        assertThat(mine).extracting(WorkspaceResponse::id).containsExactly("ws-1");
        assertThat(mine.get(0).myRole()).isEqualTo(WorkspaceRole.WRITER);
        // Counts are two grouped queries, never one count per workspace.
        verify(members, never()).countByWorkspaceId(org.mockito.ArgumentMatchers.anyString());
        verify(projects, never()).countByWorkspaceId(org.mockito.ArgumentMatchers.anyString());
    }
}
