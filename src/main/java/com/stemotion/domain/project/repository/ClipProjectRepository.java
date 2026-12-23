package com.stemotion.domain.project.repository;

import com.stemotion.domain.workspace.entity.WorkspaceRole;

import com.stemotion.core.enums.StemEnums.ScriptStatus;
import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.domain.project.entity.ClipProject;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Repository;

import java.util.List;
import org.springframework.data.jpa.repository.Lock;

@Repository
public interface ClipProjectRepository extends JpaRepository<ClipProject, String> {

    /**
     * Project lists (DB performance plan 2.2): owner name and scene count come with the row instead
     * of two queries per project. The scene count is of the current version, or of the latest one
     * when none is marked current, as ScriptService.currentVersion reads it.
     */
    String SCENE_COUNT = "(select count(s) from Scene s where s.scriptVersion.project = p and s.scriptVersion.versionNo = "
        + "  (select max(v.versionNo) from ScriptVersion v where v.project = p and (v.isCurrent = true or not exists "
        + "    (select c from ScriptVersion c where c.project = p and c.isCurrent = true))))";

    String SUMMARY_SELECT = "select new com.stemotion.domain.project.repository.ProjectSummaryRow("
        + "p.id, p.title, p.subject, p.gradeLevel, p.curriculumCode, p.totalDurationSeconds, p.scriptStatus, p.videoStatus, o.fullName, "
        + SCENE_COUNT + ", p.updatedAt) from ClipProject p join p.owner o ";

    /** Scene counts of several projects in one query: rows of (projectId, count). */
    @Query("select p.id, " + SCENE_COUNT + " from ClipProject p where p.id in :ids")
    List<Object[]> sceneCounts(@Param("ids") java.util.Collection<String> ids);

    @Query(SUMMARY_SELECT
        + "where p.workspace.id = :workspaceId and (p.archived is null or p.archived = false) order by p.createdAt desc")
    List<ProjectSummaryRow> findSummariesByWorkspace(
        @Param("workspaceId") String workspaceId);

    String WORKSPACE_WHERE = "where p.workspace.id = :workspaceId and (p.archived is null or p.archived = false) ";
    String OWNER_WHERE = "where o.id = :ownerId and (p.archived is null or p.archived = false) and (:admin = true or exists "
        + "(select m from WorkspaceMember m where m.workspace = p.workspace and m.user.id = :ownerId and m.status = :active)) ";
    String QUEUE_WHERE = "where p.scriptStatus = :inReview and (p.archived is null or p.archived = false) and (:admin = true or exists "
        + "(select m from WorkspaceMember m where m.workspace = p.workspace and m.user.id = :userId "
        + "and m.status = :active and m.role = :reviewer)) ";

    @Query(value = SUMMARY_SELECT + WORKSPACE_WHERE + "order by p.createdAt desc",
        countQuery = "select count(p) from ClipProject p " + WORKSPACE_WHERE)
    org.springframework.data.domain.Page<ProjectSummaryRow> findSummariesByWorkspace(@Param("workspaceId") String workspaceId, org.springframework.data.domain.Pageable page);

    @Query(value = SUMMARY_SELECT + OWNER_WHERE + "order by p.createdAt desc",
        countQuery = "select count(p) from ClipProject p join p.owner o " + OWNER_WHERE)
    org.springframework.data.domain.Page<ProjectSummaryRow> findSummariesByOwner(@Param("ownerId") String ownerId, @Param("admin") boolean admin,
        @Param("active") com.stemotion.core.enums.StemEnums.MemberStatus active, org.springframework.data.domain.Pageable page);

    @Query(value = SUMMARY_SELECT + QUEUE_WHERE + "order by p.createdAt desc",
        countQuery = "select count(p) from ClipProject p " + QUEUE_WHERE)
    org.springframework.data.domain.Page<ProjectSummaryRow> findReviewQueueSummaries(@Param("userId") String userId, @Param("admin") boolean admin,
        @Param("inReview") ScriptStatus inReview,
        @Param("active") com.stemotion.core.enums.StemEnums.MemberStatus active,
        @Param("reviewer") WorkspaceRole reviewer, org.springframework.data.domain.Pageable page);

    /** The owner's projects in workspaces they can still read (an admin reads all). */
    @Query(SUMMARY_SELECT
        + "where o.id = :ownerId and (p.archived is null or p.archived = false) and (:admin = true or exists "
        + "(select m from WorkspaceMember m where m.workspace = p.workspace and m.user.id = :ownerId and m.status = :active)) "
        + "order by p.createdAt desc")
    List<ProjectSummaryRow> findSummariesByOwner(
        @Param("ownerId") String ownerId,
        @Param("admin") boolean admin,
        @Param("active") com.stemotion.core.enums.StemEnums.MemberStatus active);

    /** Scripts in review in the workspaces where the user is an active reviewer (an admin sees all). */
    @Query(SUMMARY_SELECT
        + "where p.scriptStatus = :inReview and (p.archived is null or p.archived = false) and (:admin = true or exists "
        + "(select m from WorkspaceMember m where m.workspace = p.workspace and m.user.id = :userId "
        + "and m.status = :active and m.role = :reviewer)) order by p.createdAt desc")
    List<ProjectSummaryRow> findReviewQueueSummaries(
        @Param("userId") String userId,
        @Param("admin") boolean admin,
        @Param("inReview") ScriptStatus inReview,
        @Param("active") com.stemotion.core.enums.StemEnums.MemberStatus active,
        @Param("reviewer") WorkspaceRole reviewer);

    /** The ids access checks need, without loading the project row. */
    @Query("select new com.stemotion.core.security.ProjectRef(p.id, p.workspace.id, p.owner.id) "
        + "from ClipProject p where p.id = :id")
    java.util.Optional<com.stemotion.core.security.ProjectRef> findRefById(@Param("id") String id);

    List<ClipProject> findByWorkspaceIdOrderByCreatedAtDesc(String workspaceId);

    List<ClipProject> findByOwnerIdOrderByCreatedAtDesc(String ownerId);

    List<ClipProject> findByScriptStatusOrderByCreatedAtDesc(ScriptStatus scriptStatus);

    List<ClipProject> findByVideoStatusOrderByCreatedAtDesc(VideoStatus videoStatus);

    long countByWorkspaceId(String workspaceId);

    long countByWorkspaceIdAndVideoStatus(String workspaceId, VideoStatus videoStatus);

    /** Status of a workspace (BR-NEW-D), read without a lock (pre-checks, read-only transactions). */
    @Query(nativeQuery = true, value =
        "select status from workspaces where cast(id as text) = :workspaceId")
    java.util.Optional<String> workspaceStatus(@Param("workspaceId") String workspaceId);

    /** Status of the workspace a project belongs to (BR-NEW-D), read without a lock. */
    @Query(nativeQuery = true, value =
        "select w.status from clip_projects p join workspaces w on cast(w.id as text) = cast(p.workspace_id as text) "
            + "where cast(p.id as text) = :projectId")
    java.util.Optional<String> workspaceStatusOfProject(@Param("projectId") String projectId);

    /** As {@link #workspaceStatus}, holding FOR SHARE on the workspace row until the transaction ends. */
    @Query(nativeQuery = true, value =
        "select status from workspaces where cast(id as text) = :workspaceId for share")
    java.util.Optional<String> lockWorkspaceStatus(@Param("workspaceId") String workspaceId);

    /** As {@link #workspaceStatusOfProject}, holding FOR SHARE on the workspace row (not the project). */
    @Query(nativeQuery = true, value =
        "select w.status from clip_projects p join workspaces w on cast(w.id as text) = cast(p.workspace_id as text) "
            + "where cast(p.id as text) = :projectId for share of w")
    java.util.Optional<String> lockWorkspaceStatusOfProject(@Param("projectId") String projectId);

    /**
     * BR-NEW-D: the workspace status a write is checked against. In a read-write transaction the
     * workspace row stays share-locked, so a status change waits for this write to finish (and a
     * write after the change reads the new status); elsewhere it is a plain read.
     */
    default java.util.Optional<String> workspaceStatusForWrite(String workspaceId) {
        return com.stemotion.domain.workspace.service.WorkspaceGuard.inWriteTransaction()
            ? lockWorkspaceStatus(workspaceId) : workspaceStatus(workspaceId);
    }

    /** As {@link #workspaceStatusForWrite}, for a write that starts from a project. */
    default java.util.Optional<String> workspaceStatusOfProjectForWrite(String projectId) {
        return com.stemotion.domain.workspace.service.WorkspaceGuard.inWriteTransaction()
            ? lockWorkspaceStatusOfProject(projectId) : workspaceStatusOfProject(projectId);
    }

    /** Projects per subject: rows of (subject, count). */
    @Query("select p.subject, count(p) from ClipProject p group by p.subject")
    List<Object[]> countBySubject();

    /** Project count per workspace in one grouped query: rows of (workspaceId, count). */
    @Query("select p.workspace.id, count(p) from ClipProject p where p.workspace.id in :ids group by p.workspace.id")
    List<Object[]> countByWorkspaceIds(@Param("ids") java.util.Collection<String> ids);


    /**
     * SELECT ... FOR UPDATE on one project: the lock every change of scriptStatus, videoStatus or
     * archived takes first, so two decisions on a project run one after the other (BR-NEW-C).
     * Must be the first load of the project in the transaction, or the managed copy stays stale.
     */
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ClipProject p where p.id = :id")
    java.util.Optional<ClipProject> lockById(@Param("id") String id);

    /**
     * Bounds how long this transaction waits for a row lock (SET LOCAL lock_timeout). Hibernate's
     * lock-timeout hint is ignored on PostgreSQL except for NOWAIT, so the bound is set here; it
     * ends with the transaction, which keeps it safe behind the Supabase transaction pooler.
     */
    @Query(value = "select set_config('lock_timeout', :timeout, true)", nativeQuery = true)
    String setLocalLockTimeout(@Param("timeout") String timeout);

    /** Frees a project whose render could not be handed to the worker; runs after the start request committed. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Modifying(clearAutomatically = true)
    @Query("UPDATE ClipProject p SET p.videoStatus = :to WHERE p.id = :id AND p.videoStatus = :from")
    int moveVideoStatus(@Param("id") String id, @Param("from") VideoStatus from, @Param("to") VideoStatus to);
}
