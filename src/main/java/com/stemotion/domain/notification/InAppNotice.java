package com.stemotion.domain.notification;

import com.stemotion.domain.workspace.entity.WorkspaceRole;

import java.util.Set;

/**
 * Something the members of a project should hear about. {@code roles} picks who: the project's
 * active members with one of these roles, or every active member when empty. The actor, when
 * given, is never told about their own action.
 */
public record InAppNotice(String projectId, String actorId, String type, String title, String body,
                          Set<WorkspaceRole> roles) {
    public InAppNotice {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }
}
