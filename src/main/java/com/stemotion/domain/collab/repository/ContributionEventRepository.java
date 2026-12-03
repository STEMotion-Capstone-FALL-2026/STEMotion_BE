package com.stemotion.domain.collab.repository;

import com.stemotion.domain.collab.entity.ContributionEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ContributionEventRepository extends JpaRepository<ContributionEvent, String> {
    List<ContributionEvent> findByProjectIdOrderByOccurredAtDesc(String projectId);

    Page<ContributionEvent> findByProjectIdOrderByOccurredAtDesc(String projectId, Pageable pageable);

    /** Everyone who recorded one of these kinds of contribution on the project. */
    @org.springframework.data.jpa.repository.Query("select distinct e.actorId from ContributionEvent e "
        + "where e.projectId = :projectId and e.eventType in :types")
    List<String> findActorIds(@org.springframework.data.repository.query.Param("projectId") String projectId,
                              @org.springframework.data.repository.query.Param("types")
                              java.util.Collection<com.stemotion.domain.collab.entity.CollabEnums.ContributionType> types);
}
