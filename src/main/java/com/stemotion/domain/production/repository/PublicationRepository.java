package com.stemotion.domain.production.repository;

import com.stemotion.domain.production.entity.Publication;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PublicationRepository extends JpaRepository<Publication,String> {
    Optional<Publication> findByProjectIdAndPlatform(String projectId,Publication.Platform platform);
    boolean existsByProjectIdAndPlatform(String projectId,Publication.Platform platform);
    boolean existsByProjectId(String projectId);

    /** BR-NEW-E: the publications of a project, row-locked, in a stable order. */
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select pub from Publication pub where pub.project.id = :projectId order by pub.platform")
    java.util.List<Publication> lockByProjectId(@Param("projectId") String projectId);

    java.util.List<Publication> findByProjectId(String projectId);

    /**
     * One publication, row-locked: the YouTube worker writes its result under this lock, so a
     * withdrawal committed meanwhile is seen and never overwritten.
     */
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select pub from Publication pub where pub.id = :id")
    Optional<Publication> lockById(@Param("id") String id);

    /** Library rows: publication, clip, project, owner and workspace in one query, newest project first. */
    String LIBRARY = "select pub from Publication pub join fetch pub.clip join fetch pub.project p "
        + "join fetch p.owner join fetch p.workspace where pub.platform = :platform and p.videoStatus = :published "
        + "and (p.archived is null or p.archived = false) and pub.withdrawnAt is null ";

    /**
     * Same rows as LIBRARY (the clip join excludes publications without a clip) with optional
     * subject / grade filters. Flags stand in for the optional filters, so no null enum parameter
     * reaches Postgres (the reason filtering used to run in memory).
     */
    String LIBRARY_FROM = "from Publication pub join pub.clip clip join pub.project p "
        + "where pub.platform = :platform and p.videoStatus = :published and (p.archived is null or p.archived = false) "
        + "and pub.withdrawnAt is null "
        + "and (:anySubject = true or p.subject = :subject) "
        + "and (:anyGrade = true or lower(p.gradeLevel) = :grade) ";

    @Query(value = "select pub from Publication pub join fetch pub.clip join fetch pub.project p "
            + "join fetch p.owner join fetch p.workspace "
            + "where pub.platform = :platform and p.videoStatus = :published and (p.archived is null or p.archived = false) "
            + "and pub.withdrawnAt is null "
            + "and (:anySubject = true or p.subject = :subject) "
            + "and (:anyGrade = true or lower(p.gradeLevel) = :grade) order by p.createdAt desc",
        countQuery = "select count(pub) " + LIBRARY_FROM)
    org.springframework.data.domain.Page<Publication> findLibrary(@Param("platform") Publication.Platform platform,
        @Param("published") com.stemotion.core.enums.StemEnums.VideoStatus published,
        @Param("anySubject") boolean anySubject,
        @Param("subject") com.stemotion.core.enums.StemEnums.StemSubject subject,
        @Param("anyGrade") boolean anyGrade, @Param("grade") String grade, org.springframework.data.domain.Pageable page);

    /** Subjects present in the library, without loading the rows. */
    @Query("select distinct p.subject from Publication pub join pub.clip clip join pub.project p "
        + "where pub.platform = :platform and p.videoStatus = :published and (p.archived is null or p.archived = false) "
        + "and pub.withdrawnAt is null")
    java.util.List<com.stemotion.core.enums.StemEnums.StemSubject> findLibrarySubjects(
        @Param("platform") Publication.Platform platform,
        @Param("published") com.stemotion.core.enums.StemEnums.VideoStatus published);

    /** Grade levels present in the library, without loading the rows. */
    @Query("select distinct p.gradeLevel from Publication pub join pub.clip clip join pub.project p "
        + "where pub.platform = :platform and p.videoStatus = :published and (p.archived is null or p.archived = false) "
        + "and pub.withdrawnAt is null and p.gradeLevel is not null")
    java.util.List<String> findLibraryGrades(@Param("platform") Publication.Platform platform,
        @Param("published") com.stemotion.core.enums.StemEnums.VideoStatus published);

    @Query(LIBRARY + "and p.id = :projectId")
    Optional<Publication> findLibraryEntry(@Param("projectId") String projectId,
        @Param("platform") Publication.Platform platform,
        @Param("published") com.stemotion.core.enums.StemEnums.VideoStatus published);

    @Query("select pub from Publication pub where pub.platform = :platform "
        + "and pub.uploadStatus in ('PENDING', 'UPLOADING') and pub.updatedAt < :cutoff")
    java.util.List<Publication> findStaleUploads(
        @Param("platform") Publication.Platform platform,
        @Param("cutoff") java.time.LocalDateTime cutoff);

    /** Heartbeat of the uploads running on this server: keeps their rows out of the stale cleanup. */
    @org.springframework.data.jpa.repository.Modifying
    @Query("update Publication pub set pub.updatedAt = :now where pub.id in :ids "
        + "and pub.uploadStatus in ('PENDING', 'UPLOADING')")
    int touchActiveUploads(@Param("ids") java.util.Collection<String> ids,
                           @Param("now") java.time.LocalDateTime now);
}
