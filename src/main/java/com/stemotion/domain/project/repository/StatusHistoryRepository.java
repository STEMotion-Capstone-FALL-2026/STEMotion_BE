package com.stemotion.domain.project.repository;

import com.stemotion.domain.project.entity.StatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StatusHistoryRepository extends JpaRepository<StatusHistory, String> {
    List<StatusHistory> findByProjectIdOrderByCreatedAtDesc(String projectId);

    /** Everyone who moved the project into this state (who submitted it for that review). */
    default List<String> findMoversInto(String projectId, com.stemotion.domain.project.entity.ProjectStatus to) {
        return findActorsOfEvent(projectId, StatusHistory.EventType.PIPELINE_TRANSITION, to);
    }

    @org.springframework.data.jpa.repository.Query("select distinct h.changedBy.id from StatusHistory h where h.project.id = :projectId "
        + "and h.eventType = :type and h.toStatus = :to")
    List<String> findActorsOfEvent(@org.springframework.data.repository.query.Param("projectId") String projectId,
                                   @org.springframework.data.repository.query.Param("type") StatusHistory.EventType type,
                                   @org.springframework.data.repository.query.Param("to") com.stemotion.domain.project.entity.ProjectStatus to);

    /** One kind of event of a project, newest first, with the user who made it. */
    @org.springframework.data.jpa.repository.Query("select h from StatusHistory h join fetch h.changedBy where h.project.id = :projectId "
        + "and h.eventType = :type order by h.createdAt desc")
    List<StatusHistory> findEventsWithActor(@org.springframework.data.repository.query.Param("projectId") String projectId,
                                            @org.springframework.data.repository.query.Param("type") StatusHistory.EventType type);

    @org.springframework.data.jpa.repository.Query(value = "select h from StatusHistory h join fetch h.changedBy where h.project.id = :projectId "
        + "and h.eventType = :type order by h.createdAt desc",
        countQuery = "select count(h) from StatusHistory h where h.project.id = :projectId and h.eventType = :type")
    org.springframework.data.domain.Page<StatusHistory> findEventsWithActor(@org.springframework.data.repository.query.Param("projectId") String projectId,
                                            @org.springframework.data.repository.query.Param("type") StatusHistory.EventType type, org.springframework.data.domain.Pageable page);
}
