package com.commitmate.backend.project.question;

import com.commitmate.backend.common.BaseEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 공고에 남기는 "지원 전 질문" 한 개와 팀장의 답 (12/19 사용자 테스트 반영).
 * 지원하기 전에 팀 분위기나 담당 업무를 물어볼 곳이 없다는 의견(인터뷰 4번, 설문 S04)이 있어서 만들었다.
 *
 * <p>TeamLink처럼 Project 엔티티 대신 프로젝트 번호만 들고 있다 → 프로젝트 모듈 코드를 거의 안 건드린다.
 * 답은 질문당 하나, 팀장만 쓴다. 다시 쓰면 덮어쓴다.
 */
@Entity
@Table(name = "project_question", indexes = @Index(name = "idx_project_question_project", columnList = "project_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectQuestion extends BaseEntity {   // BaseEntity → 질문한 시각(createdAt)이 자동으로 채워진다

    public static final int CONTENT_MAX = 300;   // 질문·답 모두 300자까지

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;   // 어느 공고의 질문인지

    @Column(name = "asker_id", nullable = false)
    private Long askerId;     // 질문한 사람

    @Column(nullable = false, length = CONTENT_MAX)
    private String content;   // 질문 내용

    @Column(length = CONTENT_MAX)
    private String answer;    // 팀장의 답. 아직 안 달았으면 null

    private LocalDateTime answeredAt;   // 답한 시각. 아직이면 null

    public ProjectQuestion(Long projectId, Long askerId, String content) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.askerId = Objects.requireNonNull(askerId, "askerId");
        this.content = Objects.requireNonNull(content, "content");
    }

    /** 팀장이 답을 단다 (이미 있으면 새 답으로 바꾼다) */
    public void answer(String answer, LocalDateTime now) {
        this.answer = Objects.requireNonNull(answer, "answer");
        this.answeredAt = now;
    }
}
