package com.commitmate.backend.project;

import com.commitmate.backend.common.BaseEntity;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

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

    /**
     * 모집 마감일. 이 날이 지나면 매일 자정 ProjectDeadlineScheduler가 마감 처리한다(B-6). 당일까지는 모집 중
     */
    @Column(nullable = false)
    private LocalDate deadline;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    /**
     * 주당 기대 활동 시간
     */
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

    /**
     * 완료 처리된 시각. 협업 온도 평가 기간(완료 후 14일) 계산에 쓴다
     */
    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    /**
     * 목록 맨 위에 고정하는 부스트 공고 수 상한 (B-9, PRD 07장 "상단 고정은 최대 3개")
     */
    public static final int MAX_BOOST_PINNED = 3;

    /**
     * 공고 부스트 종료 시각 (A-7 결제).
     * 목록 정렬 (B-9, PRD 07장): boostedUntil이 지금보다 뒤이고 모집 중인 공고 중 결제가 먼저 끝난 순서(boostedAt)로
     * 최대 3개만 맨 위에 고정하고 "상단 노출" 배지를 붙인다. 3개를 넘는 노출 중 공고와 나머지 공고는 최신순.
     * 마감되면 boostedUntil이 남아 있어도 고정하지 않는다 (#103 리뷰 합의).
     */
    @Column(name = "boosted_until")
    private LocalDateTime boostedUntil;

    /**
     * 지금 이어지는 부스트가 시작된 시각 = 그 부스트의 결제가 끝난 시각 (B-9 상단 고정 순서).
     * 부스트 중에 연장 결제를 하면 바꾸지 않는다 → 연장해도 상단 고정 순서가 뒤로 밀리지 않는다.
     */
    @Column(name = "boosted_at")
    private LocalDateTime boostedAt;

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

    /**
     * 모집글 기본 정보를 고친다 (B-6). 모집 중일 때만 → 아니면 409 PROJECT_011.
     * 분야 개수·날짜 순서 규칙은 등록 때와 같은 검사를 다시 한다.
     */
    public void update(String title, String description, Set<ProjectField> fields,
                       LocalDate deadline, LocalDate startDate, LocalDate endDate,
                       int weeklyHours, Set<TimeSlot> timeSlots) {
        requireRecruiting();
        validateFields(fields);
        validateDates(deadline, startDate, endDate);
        this.title = Objects.requireNonNull(title, "title").strip();
        this.description = Objects.requireNonNull(description, "description").strip();
        this.fields = new HashSet<>(fields);
        this.deadline = deadline;
        this.startDate = startDate;
        this.endDate = endDate;
        this.weeklyHours = weeklyHours;
        this.timeSlots = new HashSet<>(Objects.requireNonNull(timeSlots, "timeSlots"));
    }

    /**
     * 요구 기술을 요청 목록으로 맞춘다 (B-6). 요청에 없는 기술은 지우고, 있는 기술은 값만 바꾸고, 새 기술은 추가한다.
     *
     * <p>전부 지우고 다시 넣지 않는 이유: Hibernate는 flush할 때 INSERT를 DELETE보다 먼저 보낸다.
     * 같은 기술을 지웠다가 다시 넣으면 옛 행이 지워지기 전에 새 행이 들어가서 (project_id, skill_id) 유니크에 걸린다.
     *
     * @param skillById 요청한 기술 번호 → Skill. 기술은 skill 모듈 것이라 서비스가 찾아서 넘겨준다(없는 번호는 서비스에서 400)
     */
    public void replaceSkills(List<ProjectSkill.Spec> specs, Map<Long, Skill> skillById) {
        requireRecruiting();
        Map<Long, ProjectSkill.Spec> wanted = toUniqueMap(specs, ProjectSkill.Spec::skillId, ProjectErrorCode.DUPLICATE_SKILL);

        skills.removeIf(s -> !wanted.containsKey(s.getSkillId()));   // orphanRemoval → 커밋 때 DELETE
        wanted.values().forEach(spec -> findSkill(spec.skillId()).ifPresentOrElse(
                existing -> existing.change(spec.required(), spec.requiredLevel()),
                () -> addSkill(skillById.get(spec.skillId()), spec.required(), spec.requiredLevel())));
        validateHasMandatorySkill();
    }

    /**
     * 모집 역할을 요청 목록으로 맞춘다 (B-6). 기술과 같은 방식(지우기·바꾸기·추가)이다.
     *
     * <ul>
     *   <li>정원은 충원 수 아래로 못 줄인다 → 409 PROJECT_015</li>
     *   <li>충원된 사람(팀장 포함)이 있거나 지원서가 있는 역할은 못 지운다 → 409 PROJECT_016.
     *       지원서가 project_role을 FK로 가리켜서 지우면 DB가 막는다. 팀장 역할은 충원 1 이상이라 자연히 못 지운다.</li>
     * </ul>
     *
     * @param hasApplications 이 역할에 지원서가 있는지. 지원서는 application 모듈 것이라 서비스가 넘겨준다
     */
    public void replaceRoles(List<ProjectRole.Spec> specs, Predicate<ProjectRole> hasApplications) {
        requireRecruiting();
        Map<SkillCategory, ProjectRole.Spec> wanted = toUniqueMap(specs, ProjectRole.Spec::role, ProjectErrorCode.DUPLICATE_ROLE);

        // 검사를 먼저 다 하고 나서 바꾼다 → 중간에 예외가 나도 엔티티가 반쯤 바뀐 채로 남지 않는다
        List<ProjectRole> removed = roles.stream().filter(r -> !wanted.containsKey(r.getRole())).toList();
        for (ProjectRole role : removed) {
            if (role.getFilled() > 0 || hasApplications.test(role)) {
                throw new ProjectException(ProjectErrorCode.ROLE_IN_USE);
            }
        }
        for (ProjectRole.Spec spec : wanted.values()) {
            findRole(spec.role()).filter(r -> spec.capacity() < r.getFilled()).ifPresent(r -> {
                throw new ProjectException(ProjectErrorCode.CAPACITY_BELOW_FILLED);
            });
        }

        roles.removeAll(removed);
        wanted.values().forEach(spec -> findRole(spec.role()).ifPresentOrElse(
                existing -> existing.changeCapacity(spec.capacity()),
                () -> addRole(spec.role(), spec.capacity())));
    }

    /**
     * 모집 역할을 추가한다. (project, role) 유니크라 같은 역할을 두 번 넣으면 예외
     */
    public ProjectRole addRole(SkillCategory role, int capacity) {
        boolean exists = roles.stream().anyMatch(r -> r.getRole() == role);
        if (exists) {
            throw new ProjectException(ProjectErrorCode.DUPLICATE_ROLE);
        }
        ProjectRole projectRole = new ProjectRole(this, role, capacity);
        roles.add(projectRole);
        return projectRole;
    }

    /**
     * 요구 기술을 추가한다. 같은 기술을 두 번 넣으면 예외
     */
    public ProjectSkill addSkill(Skill skill, boolean required, int requiredLevel) {
        boolean exists = skills.stream().anyMatch(s -> Objects.equals(s.getSkillId(), skill.getId()));
        if (exists) {
            throw new ProjectException(ProjectErrorCode.DUPLICATE_SKILL);
        }
        ProjectSkill projectSkill = new ProjectSkill(this, skill, required, requiredLevel);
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

    private Optional<ProjectSkill> findSkill(Long skillId) {
        return skills.stream().filter(s -> s.getSkillId().equals(skillId)).findFirst();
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

    /**
     * 프로젝트를 시작한다: CLOSED → IN_PROGRESS (B-6). 모집 중이면 먼저 마감해야 한다.
     * 다른 상태에서 부르면 409 PROJECT_014.
     */
    public void start() {
        if (status != ProjectStatus.CLOSED) {
            throw new ProjectException(ProjectErrorCode.INVALID_STATUS_TRANSITION);
        }
        this.status = ProjectStatus.IN_PROGRESS;
    }

    /**
     * 프로젝트를 완료한다: IN_PROGRESS → COMPLETED (B-6). completedAt은 협업 온도 평가 기간(완료 후 14일) 기준.
     * 다른 상태에서 부르면 409 PROJECT_014.
     */
    public void complete(LocalDateTime now) {
        if (status != ProjectStatus.IN_PROGRESS) {
            throw new ProjectException(ProjectErrorCode.INVALID_STATUS_TRANSITION);
        }
        this.status = ProjectStatus.COMPLETED;
        this.completedAt = Objects.requireNonNull(now, "now");
    }

    /**
     * 모집 마감일이 오늘보다 앞인지. 마감일 당일까지는 모집 중이다 (C-2 지원 검사와 같은 기준)
     */
    public boolean isDeadlinePassed(LocalDate today) {
        return deadline.isBefore(today);
    }

    public boolean isLeader(Long userId) {
        return leaderId.equals(userId);
    }


    /**
     * 공고 부스트를 days일 늘린다 (A-7 결제). 이미 부스트 중이면 남은 기간 뒤에 이어 붙인다.
     * 모집 중이 아니면 409 NOT_RECRUITING (결제 쪽에서 토스 결제를 취소한다).
     */
    public void extendBoost(LocalDateTime now, int days) {
        requireRecruiting(); // 결제창에 있는 사이에 마감됐을 수 있다
        boolean boosting = boostedUntil != null && boostedUntil.isAfter(now);
        if (!boosting) {
            this.boostedAt = now; // 새 부스트 시작 (B-9 상단 고정 순서). 연장이면 처음 시작 시각을 유지
        }
        LocalDateTime start = boosting ? boostedUntil : now;
        this.boostedUntil = start.plusDays(days);
    }

    private void requireRecruiting() {
        if (status != ProjectStatus.RECRUITING) {
            throw new ProjectException(ProjectErrorCode.NOT_RECRUITING);
        }
    }

    /**
     * 목록을 키 → 값 Map으로 바꾼다. 같은 키가 두 번 나오면 해당 중복 에러(400). 요청 순서는 유지
     */
    private static <K, V> Map<K, V> toUniqueMap(List<V> values, Function<V, K> key, ProjectErrorCode duplicateError) {
        Map<K, V> map = new LinkedHashMap<>();
        for (V value : values) {
            if (map.putIfAbsent(key.apply(value), value) != null) {
                throw new ProjectException(duplicateError);
            }
        }
        return map;
    }

    private static void validateFields(Set<ProjectField> fields) {
        if (fields == null || fields.size() < MIN_FIELDS || fields.size() > MAX_FIELDS) {
            throw new ProjectException(ProjectErrorCode.INVALID_FIELD_COUNT);
        }
    }

    /**
     * 모집 마감일 ≤ 시작일 ≤ 종료일. 같은 날은 허용(문서: "앞이면 400")
     */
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
