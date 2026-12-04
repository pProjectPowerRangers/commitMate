package com.commitmate.backend.application;

import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRole;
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
@Entity     // 이 클래스 하나가 DB 테이블 하나라고 JPA에 알려줌
@Table(name = "application",    // 테이블 이름
        uniqueConstraints = @UniqueConstraint(      // 한 사람은 한 프로젝트에 한장의 지원서만 제출 가능
                name = Application.UNIQUE_APPLICANT,  // 문자열 대신 상수. 서비스의 중복 지원 판별과 같은 값을 씀
                columnNames = {"project_id", "applicant_id"}))
@Getter     // Lombok이 getXxx()를 만들어줌
@NoArgsConstructor(access = AccessLevel.PROTECTED)  // JPA용 기본 생성자. 밖에서는 submit()으로만 만들게 막음.
public class Application {

    // 유니크 제약 이름. 정해 두면 에러 로그로 알 수 있고, 서비스가 이 이름으로 중복 지원을 판별한다
    // (테이블 설정과 서비스가 같은 상수를 써서, 이름을 바꿔도 판별이 조용히 깨지지 않음)
    public static final String UNIQUE_APPLICANT = "uk_application_project_applicant";


    /**
     * 지원 동기 최대 글자 수.
     * 요청 DTO에는 @Size를 두지 않고 @NotBlank만 둔다. @Size는 length()로 세서 이모지를 2자로 치기 때문에,
     * 길이는 validateMotivation()이 codePoint로 검사한다 (#57 리뷰)
     */
    public static final int MOTIVATION_MAX_LENGTH = 500;

    @Id     // 이 필드가 기본키(PK)라는 뜻.
    @GeneratedValue(strategy = GenerationType.IDENTITY) // MySQL AUTO_INCREMENT가 번호 매김. INSERT를 해야 id가 생김.
    private Long id;        // long과 다르게 null 담을 수 있음.

    // LAZY: 지원서를 읽을 때 프로젝트까지 바로 SELECT하지 않고, 실제로 쓸 때 가져온다
    @ManyToOne(fetch = FetchType.LAZY, optional = false)    // "지원서 여러 개가 프로젝트 하나에 속한다(N:1)"는 뜻
    @JoinColumn(name = "project_id", nullable = false)      // 테이블 모양은 그대로고, 자바에서 객체로 다룰 수 있게 됨ㅂ
    private Project project;

    /** 지원한 역할 (예: 이 프로젝트의 BACKEND 모집 행). 반드시 project 소속이어야 한다 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "role_id", nullable = false)
    private ProjectRole role;

    // TODO(#59 User 머지 후): @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "applicant_id") User applicant 로 교체
    @Column(name = "applicant_id", nullable = false)
    private Long applicantId;

    // DB 쪽 최후의 방어선: 자바 검증을 빼먹고 저장해도 VARCHAR(500)이 막는다 (이때는 500 서버 에러)
    @Column(nullable = false, length = MOTIVATION_MAX_LENGTH)
    private String motivation;

    @Enumerated(EnumType.STRING) // 숫자(ORDINAL)로 저장하면 enum 순서를 바꿀 때 데이터가 꼬임
    @Column(nullable = false, length = 20)
    private ApplicationStatus status;

    /** 지원일. 지원자 목록 정렬 동점일 때 3순위(먼저 지원한 사람 위). 재지원하면 새로 찍힘 */
    @Column(name = "applied_at", nullable = false)
    private LocalDateTime appliedAt;

    @Version    // version은 "내가 읽었을 때랑 지금이 같을 때만 저장해"라는 확인 번호.
    private Long version;

    // 프라이빗 생성자: 이 클래스 안에서만 부를 수 있음. 밖에서는 아래의 submit()을 통해서만 만들 수 있음.
    // project와 applicantId는 재지원해도 안 바뀌는 값이라 여기서 넣음.
    private Application(Project project, ProjectRole role, Long applicantId, String motivation, LocalDateTime now) {
        this.project = Objects.requireNonNull(project, "project");
        this.applicantId = Objects.requireNonNull(applicantId, "applicantId");
        fill(role, motivation, now);
    }

    /**
     * 새 지원서를 만든다 (상태 PENDING).
     *
     * <p>now를 밖에서 받는 이유: 테스트에서 시간을 고정할 수 있게. 서비스에서는 LocalDateTime.now(clock)을 넘긴다 (서울 시간, TimeConfig).
     * 중복 지원·내 프로젝트·마감 검사는 다른 지원서·프로젝트 상태를 봐야 해서 ApplicationService에서 한다.
     */
    public static Application submit(Project project, ProjectRole role, Long applicantId,
                                     String motivation, LocalDateTime now) {
        return new Application(project, role, applicantId, motivation, now);
    }

    /** 지원자가 취소: PENDING → CANCELED */
    public void cancel() {
        requireStatus(ApplicationStatus.PENDING, "cancel"); // 지금 PENDING인지 확인.
        this.status = ApplicationStatus.CANCELED;   // 통과하면 변경.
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
    public void reapply(ProjectRole role, String motivation, LocalDateTime now) {
        requireStatus(ApplicationStatus.CANCELED, "reapply");
        fill(role, motivation, now);
    }

    public boolean isPending() {
        return status == ApplicationStatus.PENDING;
    }   // 밖에서 app.getStatus() == ApplicationStatus.PENDING이라고 길게 쓰는 대신 쓰는 편의 메서드

    /**
     * 생성과 재지원이 같이 쓰는 부분: 값 검증 후 PENDING으로.
     * 검증을 모두 끝낸 뒤에 필드를 바꾼다 → 중간에 예외가 나도 이전 값이 그대로 남는다
     */
    private void fill(ProjectRole role, String motivation, LocalDateTime now) {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(now, "now");
        requireRoleOfThisProject(role);     // 검사 1: 역할 소속
        String validMotivation = validateMotivation(motivation);    // 검사 2: 동기

        this.role = role;       // ↓ 여기부터는 검사를 다 통과한 뒤에만 실행
        this.motivation = validMotivation;
        this.appliedAt = now;
        this.status = ApplicationStatus.PENDING;
    }

    /**
     * 역할이 이 지원서의 프로젝트 소속인지 확인한다 (#57 리뷰: 다른 프로젝트의 roleId로 지원하는 것 막기).
     * 저장 전(id 없음)에는 같은 객체인지, 저장 후에는 id로 비교한다. 프록시의 getId()는 SELECT를 하지 않는다
     */
    private void requireRoleOfThisProject(ProjectRole role) {
        Project roleProject = role.getProject();
        boolean same = roleProject == project       // 아직 저장 전(id가 null)이면 같은 객체인지로 비교
                || (project.getId() != null && project.getId().equals(roleProject.getId()));    // 저장된 뒤에는 id로 비교
        if (!same) {
            throw new ApplyException(ApplyErrorCode.ROLE_NOT_IN_PROJECT);
        }
    }

    // 공통 검사기.
    private void requireStatus(ApplicationStatus expected, String action) {
        if (this.status != expected) {      // enum은 ==, !=로 비교해도 안전. (문자열은 equals()를 써야 하는 것과 달리)
            throw new InvalidApplicationStateException(this.status, action);
        }
    }

    /**
     * 동기: 비어 있으면 안 되고, 앞뒤 공백을 뺀 뒤 500자 이내.
     *
     * <p>DB(VARCHAR(500))에 가기 전에 먼저 막아서, 사용자에게 500 서버 에러 대신
     * "500자 이내로 입력해 주세요" 메시지와 400을 돌려주려고 둔다.
     * <p>글자 수는 length()가 아니라 codePointCount()로 센다.
     * length()는 이모지(😀)를 2로 세지만, MySQL utf8mb4 VARCHAR(500)는 1글자로 센다 → DB 기준과 맞춤.
     */
    static String validateMotivation(String motivation) {   // 검사만 하는게 아니라 다듬은 값 돌려줌
        if (motivation == null || motivation.isBlank()) {
            throw new ApplyException(ApplyErrorCode.INVALID_MOTIVATION, "지원 동기를 입력해 주세요");
        }
        String trimmed = motivation.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        if (length > MOTIVATION_MAX_LENGTH) {
            throw new ApplyException(ApplyErrorCode.INVALID_MOTIVATION,
                    "지원 동기는 " + MOTIVATION_MAX_LENGTH + "자 이내로 입력해 주세요 (지금 " + length + "자)");
        }
        return trimmed;
    }
}
