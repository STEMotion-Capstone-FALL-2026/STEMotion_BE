package com.stemotion.domain.project.repository;

import com.stemotion.domain.project.entity.StatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

@Repository
public interface StatusHistoryRepository extends JpaRepository<StatusHistory, String> {
    List<StatusHistory> findByProjectIdOrderByCreatedAtDesc(String projectId);

    /** Everyone who moved the project into this state (who submitted it for that review). */
    default List<String> findMoversInto(String projectId, com.stemotion.domain.project.entity.ProjectStatus to) {
        return findActorsOfEvent(projectId, StatusHistory.EventType.PIPELINE_TRANSITION, to);
    }

    @Query("select distinct h.changedBy.id from StatusHistory h where h.project.id = :projectId "
        + "and h.eventType = :type and h.toStatus = :to")
    List<String> findActorsOfEvent(@Param("projectId") String projectId,
                                   @Param("type") StatusHistory.EventType type,
                                   @Param("to") com.stemotion.domain.project.entity.ProjectStatus to);

    /** When the project moved into this state, oldest first. */
    @Query("select h.createdAt from StatusHistory h where h.project.id = :projectId "
        + "and h.eventType = :type and h.toStatus = :to order by h.createdAt")
    List<java.time.LocalDateTime> findTimesOfEvent(@Param("projectId") String projectId,
                                                   @Param("type") StatusHistory.EventType type,
                                                   @Param("to") com.stemotion.domain.project.entity.ProjectStatus to);

    /** One kind of event of a project, newest first, with the user who made it. */
    @Query("select h from StatusHistory h join fetch h.changedBy where h.project.id = :projectId "
        + "and h.eventType = :type order by h.createdAt desc")
    List<StatusHistory> findEventsWithActor(@Param("projectId") String projectId,
                                            @Param("type") StatusHistory.EventType type);

    @Query(value = "select h from StatusHistory h join fetch h.changedBy where h.project.id = :projectId "
        + "and h.eventType = :type order by h.createdAt desc",
        countQuery = "select count(h) from StatusHistory h where h.project.id = :projectId and h.eventType = :type")
    org.springframework.data.domain.Page<StatusHistory> findEventsWithActor(@Param("projectId") String projectId,
                                            @Param("type") StatusHistory.EventType type, org.springframework.data.domain.Pageable page);
}
