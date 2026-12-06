package com.commitmate.backend.project;

import org.springframework.data.jpa.repository.JpaRepository;

/** 목록·검색(QueryDSL)은 ProjectRepositoryCustom → ProjectRepositoryCustomImpl (B-2) */
public interface ProjectRepository extends JpaRepository<Project, Long>, ProjectRepositoryCustom {
}
