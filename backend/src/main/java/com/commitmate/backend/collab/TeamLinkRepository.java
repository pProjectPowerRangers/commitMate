package com.commitmate.backend.collab;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TeamLinkRepository extends JpaRepository<TeamLink, Long> {

    /** 추가한 순서대로 */
    List<TeamLink> findAllByProjectIdOrderByIdAsc(Long projectId);

    long countByProjectId(Long projectId);

    Optional<TeamLink> findByIdAndProjectId(Long id, Long projectId);

    /** 목록 화면: 프로젝트별 링크 수를 한 번에 [projectId, count] */
    @Query("select l.projectId, count(l) from TeamLink l where l.projectId in :projectIds group by l.projectId")
    List<Object[]> countGroupByProjectId(@Param("projectIds") Collection<Long> projectIds);
}
