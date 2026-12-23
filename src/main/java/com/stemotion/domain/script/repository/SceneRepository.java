package com.stemotion.domain.script.repository;

import com.stemotion.domain.script.entity.Scene;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

@Repository
public interface SceneRepository extends JpaRepository<Scene, String> {

    @Query("select s.scriptVersion.project.id from Scene s where s.id = :id")
    java.util.Optional<String> findProjectIdById(@Param("id") String id);

    List<Scene> findByScriptVersionIdOrderByOrderNoAsc(String versionId);

    @Query("select count(f) > 0 from FeedbackComment f where f.scene.id = :sceneId")
    boolean hasFeedback(@Param("sceneId") String sceneId);

    /** Notes written on the scenes of one version (replies left out), oldest first: [scene id, content]. */
    @Query("select f.scene.id, f.content from FeedbackComment f where f.scene.scriptVersion.id = :versionId "
        + "and f.parent is null order by f.createdAt")
    List<Object[]> findNotesByVersionId(@Param("versionId") String versionId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Scene s where s.scriptVersion.id = :versionId order by s.orderNo")
    List<Scene> findForUpdateByScriptVersionId(@Param("versionId") String versionId);

    void deleteByScriptVersionId(String versionId);
}
