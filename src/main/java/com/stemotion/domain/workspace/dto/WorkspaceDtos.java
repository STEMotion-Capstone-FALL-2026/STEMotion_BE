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
        String googleEmail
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
                user.getGoogleIdentity() == null ? null : user.getGoogleIdentity().getEmail()
            );
        }
    }

    public record CandidateUserResponse(
        String id,
        String fullName,
        String email,
        String username,
        String googleEmail
    ) {
        public static CandidateUserResponse from(User user) {
            return new CandidateUserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getUsername(),
                user.getGoogleIdentity() == null ? null : user.getGoogleIdentity().getEmail());
        }
    }
}
