package com.commitmate.backend.project;

import com.commitmate.backend.common.BaseEntity;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.matching.TimeSlot;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 프로젝트(모집글) 엔티티 (B-1, 상세 설계 6장).
 *
 * <ul>
 *   <li>ProjectSkill·ProjectRole은 프로젝트와 함께 저장·삭제되는 묶음이라 cascade ALL + orphanRemoval.
 *       프로젝트만 save하면 자식도 같이 저장된다.</li>
 *   <li>분야(fields)·시간대(timeSlots)는 값 목록이라 별도 엔티티 없이 @ElementCollection으로 둔다.</li>
 *   <li>날짜 순서·분야 개수 같은 규칙은 생성자에서 검사한다 → 서비스가 검사를 빼먹어도 잘못된 프로젝트가 만들어지지 않는다.</li>
 * </ul>
 */
@Entity
@Table(name = "project")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Project extends BaseEntity {

    public static final int MIN_FIELDS = 1;
    public static final int MAX_FIELDS = 3;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // TODO(A-1 머지 후): @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "leader_id") User leader 로 교체
    @Column(name = "leader_id", nullable = false)
    private Long leaderId;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, length = 2000)
    private String description;

    @ElementCollection
    @CollectionTable(name = "project_field", joinColumns = @JoinColumn(name = "project_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "field", nullable = false, length = 20)
    private Set<ProjectField> fields = new HashSet<>();

    /** 모집 마감일. 이 날이 지나면 매일 자정 @Scheduled 작업이 마감 처리한다(2주차) */
    @Column(nullable = false)
    private LocalDate deadline;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    /** 주당 기대 활동 시간 */
    @Column(name = "weekly_hours", nullable = false)
    private int weeklyHours;

    @ElementCollection
    @CollectionTable(name = "project_time_slot", joinColumns = @JoinColumn(name = "project_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "time_slot", nullable = false, length = 20)
    private Set<TimeSlot> timeSlots = new HashSet<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProjectStatus status;

    /** 완료 처리된 시각. 협업 온도 평가 기간(완료 후 14일) 계산에 쓴다 */
    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    /** 공고 부스트 종료 시각 (현서 결제, 2순위). 정렬 규칙은 3주차 월요일에 현서와 정한다 */
    @Column(name = "boosted_until")
    private LocalDateTime boostedUntil;

    @OneToMany(mappedBy = "project", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ProjectSkill> skills = new ArrayList<>();

    @OneToMany(mappedBy = "project", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ProjectRole> roles = new ArrayList<>();

    @Builder
    private Project(Long leaderId, String title, String description, Set<ProjectField> fields,
                    LocalDate deadline, LocalDate startDate, LocalDate endDate,
                    int weeklyHours, Set<TimeSlot> timeSlots) {
        validateFields(fields);
        validateDates(deadline, startDate, endDate);
        this.leaderId = Objects.requireNonNull(leaderId, "leaderId");
        this.title = Objects.requireNonNull(title, "title").strip();
        this.description = Objects.requireNonNull(description, "description").strip();
        this.fields = new HashSet<>(fields);
        this.deadline = deadline;
        this.startDate = startDate;
        this.endDate = endDate;
        this.weeklyHours = weeklyHours;
        this.timeSlots = new HashSet<>(Objects.requireNonNull(timeSlots, "timeSlots"));
        this.status = ProjectStatus.RECRUITING;
    }

    /** 모집 역할을 추가한다. (project, role) 유니크라 같은 역할을 두 번 넣으면 예외 */
    public ProjectRole addRole(SkillCategory role, int capacity) {
        boolean exists = roles.stream().anyMatch(r -> r.getRole() == role);
        if (exists) {
            throw new ProjectException(ProjectErrorCode.DUPLICATE_ROLE);
        }
        ProjectRole projectRole = new ProjectRole(this, role, capacity);
        roles.add(projectRole);
        return projectRole;
    }

    /** 요구 기술을 추가한다. 같은 기술을 두 번 넣으면 예외 */
    public ProjectSkill addSkill(Long skillId, boolean required, int requiredLevel) {
        boolean exists = skills.stream().anyMatch(s -> s.getSkillId().equals(skillId));
        if (exists) {
            throw new ProjectException(ProjectErrorCode.DUPLICATE_SKILL);
        }
        ProjectSkill projectSkill = new ProjectSkill(this, skillId, required, requiredLevel);
        skills.add(projectSkill);
        return projectSkill;
    }

    /**
     * 팀장 자리를 채운다. 팀장도 역할 하나를 맡아 인원에 포함된다(상세 설계 1장).
     * 그래서 팀장 역할은 반드시 모집 역할 중 하나여야 하고, 그 역할의 충원 수가 1 오른다.
     */
    public void assignLeaderRole(SkillCategory leaderRole) {
        ProjectRole role = findRole(leaderRole)
                .orElseThrow(() -> new ProjectException(ProjectErrorCode.LEADER_ROLE_NOT_RECRUITED));
        role.increaseFilled();
    }

    /**
     * 요구 기술이 필수(required = true)를 1개 이상 포함하는지 검사한다.
     * PR #52 합의: 계산기는 요구 기술 0개면 예외이고, 추천 이유·배지가 필수 기술 기준이라 우대만으로는 등록 불가.
     * 기술을 모두 추가한 뒤 서비스에서 한 번 호출한다.
     */
    public void validateHasMandatorySkill() {
        boolean hasMandatory = skills.stream().anyMatch(ProjectSkill::isRequired);
        if (!hasMandatory) {
            throw new ProjectException(ProjectErrorCode.NO_MANDATORY_SKILL);
        }
    }

    public Optional<ProjectRole> findRole(SkillCategory role) {
        return roles.stream().filter(r -> r.getRole() == role).findFirst();
    }

    /**
     * 모든 모집 역할의 정원이 찼는지. C-3 승인 직후 이 값이 true면 close()를 부른다.
     * 모집 역할이 하나도 없으면 false (등록 시 1개 이상이라 실제로는 생기지 않음).
     */
    public boolean isAllRolesFull() {
        return !roles.isEmpty() && roles.stream().allMatch(ProjectRole::isFull);
    }

    /**
     * 모집을 마감한다: RECRUITING → CLOSED (상세 설계 5장).
     * 정원 충족(C-3 승인)과 마감일 경과(2주차 @Scheduled) 두 곳이 같이 쓴다.
     * 모집 중이 아니면 409 NOT_RECRUITING.
     */
    public void close() {
        if (status != ProjectStatus.RECRUITING) {
            throw new ProjectException(ProjectErrorCode.NOT_RECRUITING);
        }
        this.status = ProjectStatus.CLOSED;
    }

    public boolean isLeader(Long userId) {
        return leaderId.equals(userId);
    }

    private static void validateFields(Set<ProjectField> fields) {
        if (fields == null || fields.size() < MIN_FIELDS || fields.size() > MAX_FIELDS) {
            throw new ProjectException(ProjectErrorCode.INVALID_FIELD_COUNT);
        }
    }

    /** 모집 마감일 ≤ 시작일 ≤ 종료일. 같은 날은 허용(문서: "앞이면 400") */
    private static void validateDates(LocalDate deadline, LocalDate startDate, LocalDate endDate) {
        Objects.requireNonNull(deadline, "deadline");
        Objects.requireNonNull(startDate, "startDate");
        Objects.requireNonNull(endDate, "endDate");
        if (endDate.isBefore(startDate)) {
            throw new ProjectException(ProjectErrorCode.END_BEFORE_START);
        }
        if (startDate.isBefore(deadline)) {
            throw new ProjectException(ProjectErrorCode.START_BEFORE_DEADLINE);
        }
    }
}
