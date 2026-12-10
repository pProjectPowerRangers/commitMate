package com.commitmate.backend.project;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** 목록·검색(QueryDSL)은 ProjectRepositoryCustom → ProjectRepositoryCustomImpl (B-2) */
public interface ProjectRepository extends JpaRepository<Project, Long>, ProjectRepositoryCustom {

    /** D-5 마이페이지 "내가 만든 프로젝트": 최신 등록순. roles·skills·fields는 batch fetch로 모아서 읽는다 */
    List<Project> findByLeaderIdOrderByCreatedAtDescIdDesc(Long leaderId);
}
