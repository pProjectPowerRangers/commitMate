package com.commitmate.backend.application;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 지원서 엔티티 (C-2).
 *
 * <ul>
 *   <li>상태는 setter 없이 메서드(cancel, approve, reject, reapply)로만 바꾼다.
 *       잘못된 전이는 엔티티가 직접 막는다 → 서비스가 상태 검사를 빼먹어도 안전</li>
 *   <li>(project_id, applicant_id) 유니크: 한 사람은 한 프로젝트에 지원서 한 장.
 *       동시에 두 번 눌러도 DB가 두 번째를 막는다 (C-6 동시성)</li>
 *   <li>취소는 행 삭제가 아니라 상태만 CANCELED. 재지원하면 같은 행을 PENDING으로 되돌린다</li>
 *   <li>version: 낙관적 락. "팀장 승인"과 "지원자 취소"가 동시에 들어오면 하나만 성공</li>
 * </ul>
 *
 * <p>참고: ERD 초안 결정 2(재지원), 결정 3(version)
 */
@Entity
@Table(
        name = "application",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_application_project_applicant",
                columnNames = {"project_id", "applicant_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA용 기본 생성자. 밖에서는 submit()으로만 만들게 막음
public class Application {

    /** 지원 동기 최대 글자 수. 요청 DTO의 @Size도 이 값을 쓰면 숫자가 한 곳에서 관리됨 */
    public static final int MOTIVATION_MAX_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY) // MySQL AUTO_INCREMENT
    private Long id;

    // TODO(B-1 머지 후): @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "project_id") Project project 로 교체
    @Column(name = "project_id", nullable = false)
    private Long projectId;

    // TODO(B-1 머지 후): @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "role_id") ProjectRole role 로 교체
    @Column(name = "role_id", nullable = false)
    private Long roleId;

    // TODO(A-1 머지 후): @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "applicant_id") User applicant 로 교체
    @Column(name = "applicant_id", nullable = false)
    private Long applicantId;

    @Column(nullable = false, length = MOTIVATION_MAX_LENGTH)
    private String motivation;

    @Enumerated(EnumType.STRING) // 숫자(ORDINAL)로 저장하면 enum 순서를 바꿀 때 데이터가 꼬임
    @Column(nullable = false, length = 20)
    private ApplicationStatus status;

    /** 지원일. 지원자 목록 정렬 동점일 때 3순위(먼저 지원한 사람 위). 재지원하면 새로 찍힘 */
    @Column(name = "applied_at", nullable = false)
    private LocalDateTime appliedAt;

    @Version
    private Long version;

    private Application(Long projectId, Long roleId, Long applicantId, String motivation, LocalDateTime now) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.applicantId = Objects.requireNonNull(applicantId, "applicantId");
        fill(roleId, motivation, now);
    }

    /**
     * 새 지원서를 만든다 (상태 PENDING).
     *
     * <p>now를 밖에서 받는 이유: 테스트에서 시간을 고정할 수 있게. 서비스에서는 LocalDateTime.now()를 넘긴다.
     * 중복 지원·내 프로젝트·마감·기술 0개 검사는 프로젝트 정보가 필요해서 서비스(B-1 이후)에서 한다.
     */
    public static Application submit(Long projectId, Long roleId, Long applicantId,
                                     String motivation, LocalDateTime now) {
        return new Application(projectId, roleId, applicantId, motivation, now);
    }

    /** 지원자가 취소: PENDING → CANCELED */
    public void cancel() {
        requireStatus(ApplicationStatus.PENDING, "cancel");
        this.status = ApplicationStatus.CANCELED;
    }

    /** 팀장이 승인: PENDING → APPROVED. 정원 확인·TeamMember 생성은 C-3 서비스에서 */
    public void approve() {
        requireStatus(ApplicationStatus.PENDING, "approve");
        this.status = ApplicationStatus.APPROVED;
    }

    /** 팀장이 거절: PENDING → REJECTED */
    public void reject() {
        requireStatus(ApplicationStatus.PENDING, "reject");
        this.status = ApplicationStatus.REJECTED;
    }

    /**
     * 취소했던 지원서로 다시 지원: CANCELED → PENDING.
     * 역할·동기·지원일을 새 값으로 덮어쓴다 (예전 내용은 남지 않음).
     */
    public void reapply(Long roleId, String motivation, LocalDateTime now) {
        requireStatus(ApplicationStatus.CANCELED, "reapply");
        fill(roleId, motivation, now);
    }

    public boolean isPending() {
        return status == ApplicationStatus.PENDING;
    }

    /** 생성과 재지원이 같이 쓰는 부분: 값 검증 후 PENDING으로 */
    private void fill(Long roleId, String motivation, LocalDateTime now) {
        this.roleId = Objects.requireNonNull(roleId, "roleId");
        this.motivation = validateMotivation(motivation);
        this.appliedAt = Objects.requireNonNull(now, "now");
        this.status = ApplicationStatus.PENDING;
    }

    private void requireStatus(ApplicationStatus expected, String action) {
        if (this.status != expected) {
            throw new InvalidApplicationStateException(this.status, action);
        }
    }

    /**
     * 동기: 비어 있으면 안 되고, 앞뒤 공백을 뺀 뒤 500자 이내.
     *
     * <p>글자 수는 length()가 아니라 codePointCount()로 센다.
     * length()는 이모지(😀)를 2로 세지만, MySQL utf8mb4 VARCHAR(500)는 1글자로 센다 → DB 기준과 맞춤.
     */
    static String validateMotivation(String motivation) {
        if (motivation == null || motivation.isBlank()) {
            throw new IllegalArgumentException("지원 동기를 입력해 주세요");
        }
        String trimmed = motivation.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        if (length > MOTIVATION_MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "지원 동기는 " + MOTIVATION_MAX_LENGTH + "자 이내로 입력해 주세요 (지금 " + length + "자)");
        }
        return trimmed;
    }
}
