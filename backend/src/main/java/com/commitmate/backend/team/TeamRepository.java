package com.commitmate.backend.team;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TeamRepository extends JpaRepository<Team, Long> {

    /** 팀원까지 한 번에 가져온다(fetch join) → 팀원 수만큼 쿼리가 더 나가는 N+1 방지 */
    @EntityGraph(attributePaths = "members")
    Optional<Team> findByProjectId(Long projectId);
}
