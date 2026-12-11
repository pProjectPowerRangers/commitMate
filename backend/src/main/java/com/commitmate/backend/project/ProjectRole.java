package com.commitmate.backend.project;

import com.commitmate.backend.skill.SkillCategory;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Objects;

/**
 * 역할별 모집 인원 (예: BACKEND 2명, FRONTEND 1명).
 *
 * <ul>
 *   <li>(project, role) 유니크: 한 프로젝트에 같은 역할 행은 하나.</li>
 *   <li>version: 낙관적 락. "남은 1자리에 승인이 동시에 두 번" 막기용 (서연 C-6 동시성 제어 대상).</li>
 * </ul>
 */
@Entity
@Table(
        name = "project_role",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_project_role_project_role",
                columnNames = {"project_id", "role"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectRole {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SkillCategory role;

    /** 모집 정원 (팀장 포함) */
    @Column(nullable = false)
    private int capacity;

    /** 현재 충원 수 */
    @Column(nullable = false)
    private int filled;

    @Version
    private Long version;

    ProjectRole(Project project, SkillCategory role, int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("모집 인원은 1명 이상이어야 합니다.");
        }
        this.project = Objects.requireNonNull(project, "project");
        this.role = Objects.requireNonNull(role, "role");
        this.capacity = capacity;
        this.filled = 0;
    }

    /** 수정(PUT) 요청에서 받는 역할 한 줄. 엔티티가 DTO를 몰라도 되게 project 패키지 안의 값으로 받는다 */
    public record Spec(SkillCategory role, int capacity) {
    }

    /** 정원을 바꾼다 (B-6 수정). 이미 채워진 자리보다 적게는 못 줄인다 → 409 PROJECT_015 */
    void changeCapacity(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("모집 인원은 1명 이상이어야 합니다.");
        }
        if (capacity < filled) {
            throw new ProjectException(ProjectErrorCode.CAPACITY_BELOW_FILLED);
        }
        this.capacity = capacity;
    }

    /** 한 자리 채운다. 팀장 등록(B-1)과 승인(C-3)이 같이 쓴다 */
    public void increaseFilled() {
        if (isFull()) {
            throw new ProjectException(ProjectErrorCode.ROLE_FULL);
        }
        this.filled++;
    }

    /** 팀원이 나가면 한 자리 비운다 (5장 엣지 케이스) */
    public void decreaseFilled() {
        if (filled > 0) {
            this.filled--;
        }
    }

    public boolean isFull() {
        return filled >= capacity;
    }

    public int remaining() {
        return capacity - filled;
    }
}
