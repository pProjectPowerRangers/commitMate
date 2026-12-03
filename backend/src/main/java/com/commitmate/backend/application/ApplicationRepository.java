package com.commitmate.backend.application;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ApplicationRepository extends JpaRepository<Application, Long> {

    /** (project_id, applicant_id) 유니크라 결과는 0개 아니면 1개. Project_Id = project 필드의 id */
    Optional<Application> findByProject_IdAndApplicantId(Long projectId, Long applicantId);
}
