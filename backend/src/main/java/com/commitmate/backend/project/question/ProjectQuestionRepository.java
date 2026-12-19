package com.commitmate.backend.project.question;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProjectQuestionRepository extends JpaRepository<ProjectQuestion, Long> {

    /** 공고 상세 화면: 최근 질문이 위로 오게 */
    List<ProjectQuestion> findAllByProjectIdOrderByIdDesc(Long projectId);

    /** 다른 공고의 질문 번호로 답을 다는 걸 막으려고 공고 번호까지 같이 본다 */
    Optional<ProjectQuestion> findByIdAndProjectId(Long id, Long projectId);
}
