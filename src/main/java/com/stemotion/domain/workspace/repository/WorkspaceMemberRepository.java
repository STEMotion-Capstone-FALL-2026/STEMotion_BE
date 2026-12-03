package com.stemotion.domain.workspace.repository;

import com.stemotion.core.enums.StemEnums.MemberStatus;
import com.stemotion.domain.workspace.entity.WorkspaceMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WorkspaceMemberRepository extends JpaRepository<WorkspaceMember, String> {

    List<WorkspaceMember> findByWorkspaceIdOrderByCreatedAtAsc(String workspaceId);

    List<WorkspaceMember> findByUserId(String userId);

    /** A user's seats as plain values (one query, nothing lazy), for access checks. */
    @org.springframework.data.jpa.repository.Query("select new com.stemotion.core.security.Membership("
        + "m.workspace.id, m.role, m.status, m.isLeader, m.workspace.status) from WorkspaceMember m where m.user.id = :userId")
    List<com.stemotion.core.security.Membership> findMembershipsByUserId(
        @org.springframework.data.repository.query.Param("userId") String userId);

    Optional<WorkspaceMember> findByWorkspaceIdAndUserId(String workspaceId, String userId);

    boolean existsByWorkspaceIdAndUserId(String workspaceId, String userId);

    boolean existsByWorkspaceIdAndUserIdAndStatus(String workspaceId, String userId, MemberStatus status);

    long countByWorkspaceIdAndIsLeaderTrueAndStatus(String workspaceId, MemberStatus status);

    long countByWorkspaceId(String workspaceId);

    /** Member count per workspace in one grouped query: rows of (workspaceId, count). */
    @org.springframework.data.jpa.repository.Query("select m.workspace.id, count(m) from WorkspaceMember m where m.workspace.id in :ids group by m.workspace.id")
    List<Object[]> countByWorkspaceIds(@org.springframework.data.repository.query.Param("ids") java.util.Collection<String> ids);

    /** The user's seats with their workspace, in one query. */
    @org.springframework.data.jpa.repository.Query("select m from WorkspaceMember m join fetch m.workspace where m.user.id = :userId")
    List<WorkspaceMember> findWithWorkspaceByUserId(@org.springframework.data.repository.query.Param("userId") String userId);

    /**
     * Roles a user has acted with in the workspace's projects that follow workspace roles (projects
     * with project members keep their own fixed roles, BR-NEW-A). Evidence is the role recorded on a
     * contribution, or the role an action implies: a review decision or a returned script version
     * (REVIEWER), the first script version or a script submission (WRITER), a clip submission
     * (PRODUCER). A composition's producer column is not used: approving or returning a never-edited
     * composition creates it in the reviewer's name; composition edits are recorded as contributions.
     * Activity that names no role (a QA note, an archive) reads as UNKNOWN.
     * Ids are compared as text because some databases hold them as uuid (V13/V19); written as
     * cast(... as text) because Spring Data reads "::" in a native query as a parameter.
     */
    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value = """
        with projects as (
            select cast(p.id as text) as id from clip_projects p
            where cast(p.workspace_id as text) = :workspaceId
              and not exists (select 1 from project_members pm where cast(pm.project_id as text) = cast(p.id as text))
        )
        select case when ce.project_role in ('WRITER', 'REVIEWER', 'PRODUCER') then ce.project_role else 'UNKNOWN' end
            from contribution_events ce join projects p on p.id = cast(ce.project_id as text) where cast(ce.actor_id as text) = :userId
        union select case
                when h.event_type = 'REVIEW_DECISION' then 'REVIEWER'
                when h.to_status = 'SCRIPT_REVIEW' then 'WRITER'
                when h.to_status = 'CLIP_REVIEW' then 'PRODUCER'
                else 'UNKNOWN' end
            from status_histories h join projects p on p.id = cast(h.project_id as text) where cast(h.changed_by as text) = :userId
        union select case when v.version_no = 1 then 'WRITER' else 'REVIEWER' end
            from script_versions v join projects p on p.id = cast(v.project_id as text) where cast(v.created_by as text) = :userId
        union select 'UNKNOWN'
            from feedback_comments f join projects p on p.id = cast(f.project_id as text) where cast(f.author_id as text) = :userId
        """)
    List<String> findActivityRoles(@org.springframework.data.repository.query.Param("userId") String userId,
                                   @org.springframework.data.repository.query.Param("workspaceId") String workspaceId);

    /** A workspace's members with their user account, in one query. */
    @org.springframework.data.jpa.repository.Query("select m from WorkspaceMember m join fetch m.user where m.workspace.id = :workspaceId order by m.createdAt asc")
    List<WorkspaceMember> findWithUserByWorkspaceId(@org.springframework.data.repository.query.Param("workspaceId") String workspaceId);
}
