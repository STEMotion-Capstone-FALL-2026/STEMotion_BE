package com.stemotion.domain.workspace.entity;

import com.stemotion.core.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One person named in a workspace application; the contact is the future Leader. */
@Entity
@Table(name = "workspace_application_members")
@Getter
@Setter
@NoArgsConstructor
public class WorkspaceApplicationMember extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false, columnDefinition = "uuid")
    private WorkspaceApplication application;

    @Column(name = "position", nullable = false) private int position;
    @Column(name = "full_name", nullable = false, length = 120) private String fullName;
    @Column(name = "email", nullable = false, length = 254) private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 16)
    private WorkspaceRole role;

    @Column(name = "contact", nullable = false) private boolean contact;
}
