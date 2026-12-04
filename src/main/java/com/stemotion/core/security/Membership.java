package com.stemotion.core.security;

import com.stemotion.domain.workspace.entity.WorkspaceRole;

import com.stemotion.core.enums.StemEnums.MemberStatus;
import com.stemotion.core.enums.StemEnums.WorkspaceStatus;

/**
 * A user's seat in a workspace, read as plain values so it can be reused across a request.
 * workspaceStatus is the status of the workspace itself (BR-NEW-D); null is read as ACTIVE.
 */
public record Membership(String workspaceId, WorkspaceRole role, MemberStatus status, boolean leader,
                         WorkspaceStatus workspaceStatus) {

    public Membership(String workspaceId, WorkspaceRole role, MemberStatus status, boolean leader) {
        this(workspaceId, role, status, leader, WorkspaceStatus.ACTIVE);
    }

    public boolean active() {
        return status == MemberStatus.ACTIVE;
    }

    /** An active seat in a workspace that still accepts work (not INACTIVE or ARCHIVED). */
    public boolean activeInWritableWorkspace() {
        return active() && (workspaceStatus == null || workspaceStatus == WorkspaceStatus.ACTIVE);
    }
}
