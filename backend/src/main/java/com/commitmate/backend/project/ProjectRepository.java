package com.commitmate.backend.project;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProjectRepository extends JpaRepository<Project, Long> {
    // 목록·검색(QueryDSL)은 2주차에 추가
}
