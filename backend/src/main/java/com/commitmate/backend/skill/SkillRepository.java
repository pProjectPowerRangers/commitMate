package com.commitmate.backend.skill;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SkillRepository extends JpaRepository<Skill, Long> {
    List<Skill> findAllByOrderByIdAsc();

    List<Skill> findByNameContainingIgnoreCaseOrderByIdAsc(String keyword);
}