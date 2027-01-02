package com.commitmate.backend.collab;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LinkCategoryRepository extends JpaRepository<LinkCategory, Long> {

    /** 만든 순서대로 */
    List<LinkCategory> findAllByProjectIdOrderByIdAsc(Long projectId);

    Optional<LinkCategory> findByIdAndProjectId(Long id, Long projectId);

    boolean existsByIdAndProjectId(Long id, Long projectId);
}
