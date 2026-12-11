package com.commitmate.backend.project;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 목록·검색(QueryDSL)은 ProjectRepositoryCustom → ProjectRepositoryCustomImpl (B-2) */
public interface ProjectRepository extends JpaRepository<Project, Long>, ProjectRepositoryCustom {

    /**
     * B-6 자동 마감: 마감일이 오늘보다 앞인데 아직 모집 중인 프로젝트 → WHERE status = ? AND deadline < ? FOR UPDATE.
     * C-6: 승인과 같은 프로젝트 행 잠금을 걸어서, 자정에 승인이 겹쳐도 한 줄로 서서 차례대로 처리된다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Project> findByStatusAndDeadlineBefore(ProjectStatus status, LocalDate date);

    /**
     * C-6: 팀장의 수정·삭제·상태 변경용. 프로젝트 행을 SELECT ... FOR UPDATE로 잠그고 읽는다.
     * 승인(ApplicationService.approve, 비관적 락 모드)도 같은 행을 잠그므로, 같은 프로젝트의 수정·승인은 한 줄로 선다.
     * → 앞사람이 커밋할 때까지 기다린 뒤 최신 충원 수로 isAllRolesFull()을 판단한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Project p where p.id = :id")
    Optional<Project> findByIdForUpdate(@Param("id") Long id);

    /** D-5 마이페이지 "내가 만든 프로젝트": 최신 등록순. roles·skills·fields는 batch fetch로 모아서 읽는다 */
    List<Project> findByLeaderIdOrderByCreatedAtDescIdDesc(Long leaderId);
}
