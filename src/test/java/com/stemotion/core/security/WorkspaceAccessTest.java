package com.stemotion.core.security;

import com.stemotion.domain.auth.entity.SystemRole;

import com.stemotion.domain.workspace.entity.WorkspaceRole;

import com.stemotion.core.enums.StemEnums.MemberStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.repository.UserRepository;
import com.stemotion.domain.production.repository.RenderJobRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.workspace.entity.Workspace;
import com.stemotion.domain.workspace.entity.WorkspaceMember;
import com.stemotion.domain.workspace.repository.WorkspaceMemberRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkspaceAccessTest {
    final UserRepository users = mock(UserRepository.class);
    final WorkspaceMemberRepository members = mock(WorkspaceMemberRepository.class);
    final ClipProjectRepository projects = mock(ClipProjectRepository.class);
    final RenderJobRepository jobs = mock(RenderJobRepository.class);
    final WorkspaceAccess access = new WorkspaceAccess(users, members, projects, jobs, mock(com.stemotion.domain.review.repository.FeedbackCommentRepository.class), mock(com.stemotion.domain.collab.repository.ProjectMemberRepository.class));

    void seat(WorkspaceRole role, MemberStatus status, boolean isLeader) {
        when(members.findMembershipsByUserId("writer")).thenReturn(List.of(new Membership("one", role, status, isLeader)));
    }

    @Test
    void membersCannotReadAnotherWorkspace() {
        seat(WorkspaceRole.WRITER, MemberStatus.ACTIVE, false);
        assertThat(access.canRead("one", "writer")).isTrue();
        assertThat(access.canRead("two", "writer")).isFalse();
        assertThatThrownBy(() -> access.requireWorkspace("two", "writer", false)).isInstanceOf(ApiException.class);
    }

    @Test
    void inactiveMemberIsNotActiveAccess() {
        seat(WorkspaceRole.WRITER, MemberStatus.INACTIVE, false);
        assertThat(access.canRead("one", "writer")).isFalse();
    }

    @Test
    void workspaceLeaderCanManageWithoutGlobalAdminRole() {
        seat(WorkspaceRole.WRITER, MemberStatus.ACTIVE, true);
        assertThatCode(() -> access.requireWorkspace("one", "writer", true)).doesNotThrowAnyException();
    }

    @Test
    void ordinaryMemberCannotManageSeats() {
        seat(WorkspaceRole.WRITER, MemberStatus.ACTIVE, false);
        assertThatThrownBy(() -> access.requireWorkspace("one", "writer", true)).isInstanceOf(ApiException.class);
    }

    @Test
    void globalAdminCanAccessWorkspace() {
        when(users.findById("admin")).thenReturn(Optional.of(User.builder().systemRole(SystemRole.ADMIN).build()));
        assertThatCode(() -> access.requireWorkspace("one", "admin", true)).doesNotThrowAnyException();
    }

    @Test
    void anyWorkspaceWriterCanEditDraftEvenIfNotOriginalOwner() {
        seat(WorkspaceRole.WRITER, MemberStatus.ACTIVE, false);
        when(projects.findRefById("project")).thenReturn(Optional.of(new ProjectRef("project", "one", "other")));

        // Any active WRITER in the workspace can edit draft
        assertThatCode(() -> access.requireProject("project", "writer", true)).doesNotThrowAnyException();
        assertThatCode(() -> access.requireProject("project", "writer", false)).doesNotThrowAnyException();
    }

    @Test
    void nonWriterCannotEditDraft() {
        seat(WorkspaceRole.REVIEWER, MemberStatus.ACTIVE, false);
        when(projects.findRefById("project")).thenReturn(Optional.of(new ProjectRef("project", "one", "other")));

        // Reviewer can read, but cannot edit draft
        assertThatCode(() -> access.requireProject("project", "writer", false)).doesNotThrowAnyException();
        assertThatThrownBy(() -> access.requireProject("project", "writer", true)).isInstanceOf(ApiException.class);
    }

    @Test
    void requireAiAccessPassesForWriterOrAdmin() {
        seat(WorkspaceRole.WRITER, MemberStatus.ACTIVE, false);
        assertThatCode(() -> access.requireAiAccess("writer")).doesNotThrowAnyException();

        when(users.findById("admin")).thenReturn(Optional.of(User.builder().systemRole(SystemRole.ADMIN).build()));
        assertThatCode(() -> access.requireAiAccess("admin")).doesNotThrowAnyException();

        when(members.findMembershipsByUserId("other")).thenReturn(List.of());
        when(users.findById("other")).thenReturn(Optional.of(User.builder().systemRole(SystemRole.USER).build()));
        assertThatThrownBy(() -> access.requireAiAccess("other")).isInstanceOf(ApiException.class);
    }

    @Test
    void producersUseAiForNarrationAndCaptionsButReviewersDoNot() {
        seat(WorkspaceRole.PRODUCER, MemberStatus.ACTIVE, false);
        assertThatCode(() -> access.requireAiAccess("writer")).doesNotThrowAnyException();
        seat(WorkspaceRole.REVIEWER, MemberStatus.ACTIVE, false);
        assertThatThrownBy(() -> access.requireAiAccess("writer")).isInstanceOf(ApiException.class);
    }

    @Test
    void aiNeedsTheRoleInAWorkspaceThatAcceptsWork() {
        // BR-NEW-D: a writer whose only workspace is read-only may still read, but not call AI (409).
        when(users.findById("writer")).thenReturn(Optional.of(User.builder().systemRole(SystemRole.USER).build()));
        for (var status : List.of(com.stemotion.core.enums.StemEnums.WorkspaceStatus.INACTIVE,
                                  com.stemotion.core.enums.StemEnums.WorkspaceStatus.ARCHIVED)) {
            when(members.findMembershipsByUserId("writer")).thenReturn(List.of(
                new Membership("one", WorkspaceRole.WRITER, MemberStatus.ACTIVE, false, status)));
            assertThat(access.hasRoleAnywhere("writer", "WRITER")).isTrue();
            assertThat(access.hasWritableRoleAnywhere("writer", "WRITER")).isFalse();
            assertThatThrownBy(() -> access.requireAiAccess("writer")).isInstanceOfSatisfying(ApiException.class, e -> {
                assertThat(e.getStatus().value()).isEqualTo(409);
                assertThat(e.getCode()).isEqualTo("WORKSPACE_READ_ONLY");
            });
        }
        // One active workspace is enough.
        when(members.findMembershipsByUserId("writer")).thenReturn(List.of(
            new Membership("one", WorkspaceRole.WRITER, MemberStatus.ACTIVE, false,
                com.stemotion.core.enums.StemEnums.WorkspaceStatus.ARCHIVED),
            new Membership("two", WorkspaceRole.PRODUCER, MemberStatus.ACTIVE, false,
                com.stemotion.core.enums.StemEnums.WorkspaceStatus.ACTIVE)));
        assertThatCode(() -> access.requireAiAccess("writer")).doesNotThrowAnyException();
    }

    @Test
    void roleAnywhereIgnoresTheAccountRoleAndInactiveSeats() {
        // Account role says WRITER, but the only seat is inactive: no access.
        when(users.findById("writer")).thenReturn(Optional.of(User.builder().systemRole(SystemRole.USER).build()));
        seat(WorkspaceRole.WRITER, MemberStatus.INACTIVE, false);
        assertThat(access.hasRoleAnywhere("writer", "WRITER", "PRODUCER")).isFalse();
        // Account role says REVIEWER, but the seat is PRODUCER: access.
        when(users.findById("writer")).thenReturn(Optional.of(User.builder().systemRole(SystemRole.USER).build()));
        seat(WorkspaceRole.PRODUCER, MemberStatus.ACTIVE, false);
        assertThat(access.hasRoleAnywhere("writer", "WRITER", "PRODUCER")).isTrue();
    }

    @Test
    void oneRequestReadsTheUserMembershipsAndProjectOnce() {
        seat(WorkspaceRole.WRITER, MemberStatus.ACTIVE, false);
        when(users.findById("writer")).thenReturn(Optional.of(User.builder().systemRole(SystemRole.USER).build()));
        when(projects.findRefById("project")).thenReturn(Optional.of(new ProjectRef("project", "one", "writer")));
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
            new org.springframework.web.context.request.ServletRequestAttributes(request));
        try {
            access.requireProject("project", "writer", false);
            access.requireProject("project", "writer", true);
            assertThat(access.hasProjectRole("project", "writer", "WRITER")).isTrue();
            assertThat(access.canArchiveProject("project", "writer")).isTrue();
            assertThat(access.hasRoleAnywhere("writer", "WRITER")).isTrue();
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
        verify(users, times(1)).findById("writer");
        verify(members, times(1)).findMembershipsByUserId("writer");
        verify(projects, times(1)).findRefById("project");
    }
}
