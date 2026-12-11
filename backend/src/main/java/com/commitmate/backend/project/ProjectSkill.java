package com.commitmate.backend.project;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Objects;

/**
 * 프로젝트가 요구하는 기술 (연결 엔티티: 필수 여부·요구 레벨이 관계에 붙는다).
 * Project.addSkill()로만 만든다.
 */
@Entity
@Table(
        name = "project_skill",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_project_skill_project_skill",
                columnNames = {"project_id", "skill_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectSkill {

    public static final int MIN_LEVEL = 1;
    public static final int MAX_LEVEL = 4;
    /** 요구 레벨 기본값 (상세 설계 1장) */
    public static final int DEFAULT_LEVEL = 2;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    // TODO(#54 반영, 다음 PR에서 교체): @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "skill_id") Skill skill
    @Column(name = "skill_id", nullable = false)
    private Long skillId;

    /** true = 필수(가중치 3), false = 우대(가중치 1) */
    @Column(nullable = false)
    private boolean required;

    @Column(name = "required_level", nullable = false)
    private int requiredLevel;

    ProjectSkill(Project project, Long skillId, boolean required, int requiredLevel) {
        validateLevel(requiredLevel);
        this.project = Objects.requireNonNull(project, "project");
        this.skillId = Objects.requireNonNull(skillId, "skillId");
        this.required = required;
        this.requiredLevel = requiredLevel;
    }

    /** 수정(PUT) 요청에서 받는 요구 기술 한 줄 */
    public record Spec(Long skillId, boolean required, int requiredLevel) {
    }

    /** 필수 여부·요구 레벨을 바꾼다 (B-6 수정). 기술 자체가 바뀌면 지우고 새로 추가한다 */
    void change(boolean required, int requiredLevel) {
        validateLevel(requiredLevel);
        this.required = required;
        this.requiredLevel = requiredLevel;
    }

    private static void validateLevel(int requiredLevel) {
        if (requiredLevel < MIN_LEVEL || requiredLevel > MAX_LEVEL) {
            throw new ProjectException(ProjectErrorCode.INVALID_REQUIRED_LEVEL);
        }
    }
}
