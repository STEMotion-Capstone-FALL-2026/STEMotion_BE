package com.stemotion.domain.workspace.entity;

import com.stemotion.core.entity.BaseEntity;
import com.stemotion.core.enums.StemEnums.WorkspaceStatus;
import com.stemotion.domain.auth.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A subject department ("tổ bộ môn") that owns clip projects and members. It is never deleted
 * (BR-NEW-D): an administrator moves it between ACTIVE, INACTIVE and ARCHIVED, and the last
 * change keeps its reason, actor and time.
 */
@Entity
@Table(name = "workspaces")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Workspace extends BaseEntity {

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "department")
    private String department;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    @Builder.Default
    private WorkspaceStatus status = WorkspaceStatus.ACTIVE;

    @Column(name = "status_reason", columnDefinition = "TEXT")
    private String statusReason;

    /** User id, without a foreign key (see V30). */
    @Column(name = "status_changed_by", length = 36)
    private String statusChangedBy;

    @Column(name = "status_changed_at")
    private java.time.LocalDateTime statusChangedAt;

    /** Read-only: nothing in it may change, only be read (BR-NEW-D). */
    public boolean readOnly() {
        return status == WorkspaceStatus.INACTIVE || status == WorkspaceStatus.ARCHIVED;
    }
}
