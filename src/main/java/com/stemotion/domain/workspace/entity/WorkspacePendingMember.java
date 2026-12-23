package com.stemotion.domain.workspace.entity;

import com.stemotion.core.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A seat kept for someone who has no account yet (V39): it becomes a {@link WorkspaceMember} the
 * first time that Gmail signs in. {@code fullName} is known only for people named in an application.
 */
@Entity
@Table(name = "workspace_pending_members")
@Getter
@Setter
@NoArgsConstructor
public class WorkspacePendingMember extends BaseEntity {

    @Column(name = "workspace_id", nullable = false, length = 36) private String workspaceId;
    @Column(name = "full_name", length = 120) private String fullName;
    @Column(name = "email", nullable = false, length = 254) private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 16)
    private WorkspaceRole role;

    /** The contact of an application leads the workspace once they sign in. */
    @Column(name = "leader", nullable = false) private boolean leader;
    @Column(name = "invited_by", nullable = false, length = 36) private String invitedBy;
}
