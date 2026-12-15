package com.commitmate.backend.team;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TeamRepository extends JpaRepository<Team, Long> {

    /** 팀원까지 한 번에 가져온다(fetch join) → 팀원 수만큼 쿼리가 더 나가는 N+1 방지 */
    @EntityGraph(attributePaths = "members")
    Optional<Team> findByProjectId(Long projectId);

    /**
     * D-5 마이페이지 "소속 팀": 내가 팀원(팀장 포함)인 팀 전부.
     * 줄마다 프로젝트 제목·팀원 수·내 역할을 보여 줘서 project·members를 같이 가져온다.
     * members를 join으로 거르면 내 행만 남아 팀원 수가 틀어지므로, 조건은 exists 서브쿼리로 건다
     */
    @EntityGraph(attributePaths = {"project", "members"})
    @Query("select t from Team t where exists (select m from TeamMember m where m.team = t and m.userId = :userId)")
    List<Team> findAllByMemberUserId(@Param("userId") Long userId);

    /** B-8 프로필 "완료한 프로젝트 수": 내가 팀원(팀장 포함)이고 프로젝트가 COMPLETED인 팀 수 */
    @Query("select count(t) from Team t where t.project.status = com.commitmate.backend.project.ProjectStatus.COMPLETED"
            + " and exists (select m from TeamMember m where m.team = t and m.userId = :userId)")
    long countCompletedByMemberUserId(@Param("userId") Long userId);
}
