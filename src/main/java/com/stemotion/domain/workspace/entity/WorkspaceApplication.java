package com.stemotion.domain.workspace.entity;

import com.stemotion.core.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * An organisation's application for a workspace (V34). Sending one grants nothing: an administrator
 * approves it, which opens the workspace (WORKSPACE_CREATED), or refuses it. APPROVED marks an
 * application accepted before approving opened the workspace; approving it again opens it.
 */
@Entity
@Table(name = "workspace_applications")
@Getter
@Setter
@NoArgsConstructor
public class WorkspaceApplication extends BaseEntity {

    public enum Status { PENDING, APPROVED, REJECTED, WORKSPACE_CREATED }

    @Column(name = "organization_name", nullable = false, length = 200) private String organizationName;
    @Column(name = "team_name", nullable = false, length = 120) private String teamName;
    @Column(name = "contact_name", nullable = false, length = 120) private String contactName;
    @Column(name = "contact_email", nullable = false, length = 254) private String contactEmail;
    @Column(name = "contact_phone", nullable = false, length = 20) private String contactPhone;
    @Column(name = "purpose", nullable = false, length = 1000) private String purpose;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private Status status = Status.PENDING;

    @Column(name = "reject_reason", length = 500) private String rejectReason;
    @Column(name = "reviewed_by", length = 36) private String reviewedBy;
    @Column(name = "reviewed_at") private LocalDateTime reviewedAt;
    @Column(name = "workspace_id", length = 36) private String workspaceId;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @OneToMany(mappedBy = "application", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<WorkspaceApplicationMember> members = new ArrayList<>();

    public void addMember(String fullName, String email, WorkspaceRole role, boolean contact) {
        WorkspaceApplicationMember member = new WorkspaceApplicationMember();
        member.setApplication(this);
        member.setPosition(members.size());
        member.setFullName(fullName);
        member.setEmail(email);
        member.setRole(role);
        member.setContact(contact);
        members.add(member);
    }
}
