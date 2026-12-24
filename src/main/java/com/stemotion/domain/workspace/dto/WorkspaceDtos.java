package com.stemotion.domain.workspace.dto;

import com.stemotion.domain.workspace.entity.WorkspaceRole;

import com.fasterxml.jackson.annotation.JsonAlias;

import com.stemotion.core.enums.StemEnums.MemberStatus;
import com.stemotion.core.enums.StemEnums.WorkspaceStatus;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.workspace.entity.WorkspaceMember;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public final class WorkspaceDtos {

    private WorkspaceDtos() {}

    public record WorkspaceRequest(
        @NotBlank(message = "name is required")
        String name,
        String department,
        @NotBlank(message = "leaderUserId is required")
        String leaderUserId,
        WorkspaceRole leaderRole,
        /**
         * Everyone else seated when the workspace is created. With the leader they must be at
         * least 3 different active users covering WRITER, REVIEWER and PRODUCER (master update
         * plan M11). Not used when a workspace is renamed.
         */
        @jakarta.validation.Valid
        java.util.List<AddMemberRequest> members
    ) {}

    public record WorkspaceResponse(
        String id,
        String name,
        String department,
        long membersCount,
        long activeProjects,
        WorkspaceRole myRole,
        Boolean isLeader,
        WorkspaceStatus status,
        String statusReason,
        java.time.LocalDateTime statusChangedAt
    ) {}

    /**
     * BR-NEW-D, administrators only. A reason is required for INACTIVE, ARCHIVED and for
     * reopening an ARCHIVED workspace; INACTIVE back to ACTIVE may leave it out.
     */
    public record ChangeWorkspaceStatusRequest(
        @NotNull(message = "status is required")
        WorkspaceStatus status,
        String reason
    ) {}

    public record AddMemberRequest(
        @NotBlank(message = "userId is required")
        String userId,

        @NotNull(message = "role is required")
        WorkspaceRole role,

        /** The front end sends "isLeader", the name used in every response. */
        @JsonAlias("isLeader")
        Boolean leader
    ) {}

    /** The Leader adds a person by Gmail, or by account name when they sign in with a password. */
    public record AddMemberByLoginRequest(
        @NotBlank(message = "Vui lòng nhập Gmail hoặc tên tài khoản.")
        @jakarta.validation.constraints.Size(max = 254, message = "Gmail quá dài.")
        String login,

        @NotNull(message = "Vui lòng chọn vai trò.")
        WorkspaceRole role
    ) {}

    /** Exactly one is set: the seated member, or the seat kept until the person first signs in. */
    public record AddMemberResult(MemberResponse member, PendingMemberResponse pending) {}

    /** {@code revoked}: an administrator withdrew this Gmail's sign-in, so the seat cannot be taken. */
    public record PendingMemberResponse(
        String id,
        String fullName,
        String email,
        WorkspaceRole role,
        boolean isLeader,
        boolean revoked,
        java.time.LocalDateTime createdAt
    ) {
        public static PendingMemberResponse from(com.stemotion.domain.workspace.entity.WorkspacePendingMember row, boolean revoked) {
            return new PendingMemberResponse(row.getId(), row.getFullName(), row.getEmail(), row.getRole(),
                row.isLeader(), revoked, row.getCreatedAt());
        }
    }

    public record UpdateMemberRequest(
        WorkspaceRole role,
        MemberStatus status,
        @JsonAlias("isLeader")
        Boolean leader
    ) {}

    public record MemberResponse(
        String id,
        String userId,
        String name,
        String email,
        WorkspaceRole role,
        boolean isLeader,
        MemberStatus status,
        String username,
        String googleEmail,
        /** An administrator locked the account: the person cannot sign in. */
        boolean accountLocked
    ) {
        public static MemberResponse from(WorkspaceMember member) {
            User user = member.getUser();
            return new MemberResponse(
                member.getId(),
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                member.getRole(),
                member.isLeader(),
                member.getStatus(),
                user.getUsername(),
                user.getGoogleIdentity() == null ? null : user.getGoogleIdentity().getEmail(),
                user.getStatus() != User.UserStatus.ACTIVE
            );
        }
    }
}
