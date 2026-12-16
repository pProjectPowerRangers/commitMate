package com.commitmate.backend.collab;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TeamTaskRepository extends JpaRepository<TeamTask, Long> {

    /** 만든 순서대로 */
    List<TeamTask> findAllByProjectIdOrderByIdAsc(Long projectId);

    long countByProjectId(Long projectId);

    /** 다른 팀의 할 일 번호로 건드리지 못하게 프로젝트까지 같이 찾는다 */
    Optional<TeamTask> findByIdAndProjectId(Long id, Long projectId);
}