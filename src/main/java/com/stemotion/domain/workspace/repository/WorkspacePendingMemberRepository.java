package com.stemotion.domain.workspace.repository;

import com.stemotion.domain.workspace.entity.WorkspacePendingMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WorkspacePendingMemberRepository extends JpaRepository<WorkspacePendingMember, String> {

    List<WorkspacePendingMember> findByWorkspaceIdOrderByCreatedAtAsc(String workspaceId);

    /** In workspace order, so two sign-ins lock the same workspaces in the same order. */
    List<WorkspacePendingMember> findByEmailOrderByWorkspaceIdAsc(String email);

    boolean existsByWorkspaceIdAndEmail(String workspaceId, String email);

    long countByWorkspaceId(String workspaceId);
}
