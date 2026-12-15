package com.commitmate.backend.collab;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ProjectProgressRepository extends JpaRepository<ProjectProgress, Long> {

    Optional<ProjectProgress> findByProjectId(Long projectId);
}