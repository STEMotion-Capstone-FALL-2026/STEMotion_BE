package com.stemotion.domain.workspace.repository;

import com.stemotion.domain.workspace.entity.WorkspaceApplication;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface WorkspaceApplicationRepository extends JpaRepository<WorkspaceApplication, String> {

    boolean existsByContactEmailAndStatus(String contactEmail, WorkspaceApplication.Status status);

    /** Members come in the same query: the list shows each application's head count. */
    @EntityGraph(attributePaths = "members")
    List<WorkspaceApplication> findAllByOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = "members")
    List<WorkspaceApplication> findByStatusOrderByCreatedAtDesc(WorkspaceApplication.Status status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from WorkspaceApplication a where a.id = :id")
    Optional<WorkspaceApplication> lockById(@Param("id") String id);
}
