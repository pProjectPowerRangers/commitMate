package com.commitmate.backend.application;

import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.application.dto.ApplicationDecisionResponse;
import com.commitmate.backend.application.dto.ApplicationResponse;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRole;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.ProjectErrorCode;
import com.commitmate.backend.project.ProjectException;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 지원하기·지원 취소 (C-2), 승인·거절 (C-3).
 *
 * <p>역할 나누기: "프로젝트를 봐야 알 수 있는 규칙"(내 프로젝트, 마감, 역할)은 여기서,
 * "지원서 혼자 알 수 있는 규칙"(상태 전이, 동기 500자)은 Application 엔티티에서 검사한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true) // 클래스의 모든 메서드 기본값을 "읽기 전용 트랜잭션"으로
public class ApplicationService {

    private final ApplicationRepository applicationRepository;  // 지원서 조회&저장
    private final ProjectService projectService; // B-1의 "다른 모듈이 프로젝트가 필요할 때 쓰는 입구"
    private final UserRepository userRepository;  // A의 사용자 (#59). 보유 기술 확인용
    private final TeamService teamService;  // B-1 팀 모듈의 입구. 승인된 지원자를 팀원으로 넣을 때 (C-3)
    private final Clock clock;  // 서울 시간 기준 현재 시각 (TimeConfig). 서버가 UTC여도 날짜가 안 밀림

    /**
     * 프로젝트에 지원한다. 예전에 취소한 지원서가 있으면 새로 만들지 않고 그 행을 다시 PENDING으로 쓴다.
     *
     * @throws com.commitmate.backend.project.ProjectException 프로젝트가 없으면 404
     * @throws ApplyException 내 프로젝트 400, 마감 409, 모집 안 하는 역할 400, 기술 0개 400, 사용자 없음 404,
     *                        이미 지원 409, 거절 이력 409, 동기 오류 400
     */
    @Transactional  // 이 메서드 전체가 하나의 트랜잭션 (중간에 예외가 나면 이 안에서 바꾼 건 전부 롤백됨)
    public ApplicationResponse apply(Long userId, Long projectId, ApplicationCreateRequest request) {
        Project project = projectService.getProject(projectId); // 프로젝트를 가져와. 없으면 ProjectService가 PROJECT_001(404)을 던져.
        validateApplicable(project, userId);                    // 내 프로젝트인지, 마감됐는지 검사
        ProjectRole role = project.findRole(request.role())     // 요청한 역할("BACKEND")을 이 프로젝트의 모집 역할 중에서 찾음
                .orElseThrow(() -> new ApplyException(ApplyErrorCode.ROLE_NOT_RECRUITED));
        // 정원이 찬 역할에도 지원은 받는다 (계산 규칙 결정 3: 점수 계산하고 "정원 초과" 배지만 붙임)
        validateHasSkills(userId);  // 보유 기술이 0개인지 검사

        LocalDateTime now = LocalDateTime.now(clock);    // now를 한 번만 구해서 같이 사용
        Application application = applicationRepository.findByProject_IdAndApplicantId(projectId, userId)
                .map(existing -> reapply(existing, role, request.motivation(), now))
                .orElseGet(() -> Application.submit(project, role, userId, request.motivation(), now));

        try {
            // flush까지 해서 유니크 위반을 이 메서드 안에서 잡는다 (save만 하면 커밋 때 터져서 못 잡음)
            applicationRepository.saveAndFlush(application);
        } catch (DataIntegrityViolationException e) {
            // 같은 사람이 동시에 두 번 눌러서 둘 다 "기존 지원서 없음"을 보고 INSERT한 경우 → DB 유니크가 막음
            // 무결성 오류 중 "같은 사람이 같은 프로젝트에 두 번 지원"(유니크 위반)일 때만 409로 바꾼다
            if (isDuplicateApplication(e)) {
                throw new ApplyException(ApplyErrorCode.ALREADY_APPLIED);
            }
            throw e;  // FK 위반·길이 초과 같은 다른 오류는 원인이 가려지지 않게 그대로 던짐
        }
        return ApplicationResponse.from(application);   // 트랜잭션 안에서 DTO를 만들어서 돌려줌
    }

    /**
     * 지원을 취소한다. 행을 지우지 않고 상태만 CANCELED (ERD 결정 2).
     *
     * @throws ApplyException 없으면 404, 본인 아니면 403
     * @throws InvalidApplicationStateException PENDING이 아니면 (컨트롤러에서 409)
     */
    @Transactional
    public void cancel(Long userId, Long applicationId) {
        Application application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new ApplyException(ApplyErrorCode.APPLICATION_NOT_FOUND));   // 1. 없으면 404
        if (!application.getApplicantId().equals(userId)) {
            throw new ApplyException(ApplyErrorCode.NOT_APPLICANT);     // // 2. 남의 것이면 403
        }
        application.cancel(); // 3. 상태 변경, save 호출 없음: 트랜잭션이 끝날 때 변경 감지(dirty checking)로 UPDATE
    }

    /**
     * 팀장이 지원서를 승인한다 (C-3). 아래가 전부 한 트랜잭션이라, 중간에 하나라도 실패하면 모두 롤백된다.
     * <ol>
     *   <li>지원서 PENDING → APPROVED</li>
     *   <li>지원한 역할의 충원 수 +1 (정원이 찼으면 PROJECT_008 409)</li>
     *   <li>지원자를 팀원으로 추가 (이미 팀원이면 TEAM_001 409)</li>
     *   <li>모든 역할 정원이 찼으면 모집 마감(CLOSED) + 남은 검토 중 지원서 전부 거절</li>
     * </ol>
     *
     * <p>동시 승인(남은 1자리에 승인 두 번)은 ProjectRole·Application의 @Version이 막는다 → 늦은 쪽 APPLY_009 409.
     * 락 방식 비교·부하 테스트는 C-6에서.
     *
     * @throws ApplyException 지원서 없음 404, 팀장 아님 403, 모집 중 아님 409
     * @throws InvalidApplicationStateException PENDING이 아니면 (APPLY_008 409)
     * @throws ProjectException 역할 정원 참 (PROJECT_008 409)
     */
    @Transactional
    public ApplicationDecisionResponse approve(Long leaderId, Long applicationId) {
        Application application = getApplicationAsLeader(leaderId, applicationId);  // 1. 없으면 404, 팀장 아니면 403
        Project project = application.getProject();
        if (project.getStatus() != ProjectStatus.RECRUITING) {
            // 이미 마감·진행 중인 프로젝트에는 팀원을 더 넣지 않는다 (마감 때 남은 지원서도 이미 거절됨)
            throw new ApplyException(ApplyErrorCode.PROJECT_NOT_RECRUITING);
        }

        // 상태를 바꾸기 전에 "이미 처리됨 → 정원 참" 순서로 먼저 확인한다.
        // 순서가 거꾸로면, 이미 승인된 지원서를 다시 승인할 때(정원도 찼으면) "이미 처리됨" 대신 "정원 참"이 나간다.
        // approve()·increaseFilled()도 같은 검사를 하지만, 여기서 막으면 아무것도 바꾸기 전에 끝나서 흐름이 읽기 쉽다
        if (!application.isPending()) {
            throw new InvalidApplicationStateException(application.getStatus(), "approve");  // APPLY_008 409
        }
        ProjectRole role = application.getRole();
        if (role.isFull()) {
            throw new ProjectException(ProjectErrorCode.ROLE_FULL);     // PROJECT_008 409
        }

        application.approve();      // 2. PENDING → APPROVED (위에서 확인했지만 엔티티도 한 번 더 막음)
        role.increaseFilled();      // 3. 충원 수 +1 (ProjectRole @Version이 올라감 → 동시 승인 감지)
        teamService.addMember(project.getId(), application.getApplicantId(), role.getRole(),
                LocalDateTime.now(clock));  // 4. 팀원 추가

        int autoRejected = 0;
        if (project.isAllRolesFull()) {     // 5. 마지막 자리였으면 모집 마감 (B-1 합의, 48d8263)
            project.close();
            autoRejected = rejectRemainingPending(project.getId());
        }
        return ApplicationDecisionResponse.of(application, autoRejected);
        // save 호출 없음: 바꾼 엔티티는 전부 트랜잭션이 끝날 때 변경 감지로 UPDATE·INSERT된다
    }

    /**
     * 팀장이 지원서를 거절한다 (C-3): PENDING → REJECTED. 거절된 사람은 이 프로젝트에 다시 지원할 수 없다(APPLY_006).
     * 모집 상태와 상관없이 거절할 수 있다 (마감 뒤에 남은 지원서를 정리하는 경우도 있어서).
     *
     * @throws ApplyException 지원서 없음 404, 팀장 아님 403
     * @throws InvalidApplicationStateException PENDING이 아니면 (APPLY_008 409)
     */
    @Transactional
    public ApplicationDecisionResponse reject(Long leaderId, Long applicationId) {
        Application application = getApplicationAsLeader(leaderId, applicationId);
        application.reject();
        return ApplicationDecisionResponse.of(application, 0);
    }

    /** 지원서를 찾고, 요청한 사람이 그 프로젝트의 팀장인지 확인한다 (승인·거절 공통) */
    private Application getApplicationAsLeader(Long leaderId, Long applicationId) {
        Application application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new ApplyException(ApplyErrorCode.APPLICATION_NOT_FOUND));    // 404
        if (!application.getProject().isLeader(leaderId)) {
            throw new ApplyException(ApplyErrorCode.NOT_LEADER);    // 403
        }
        return application;
    }

    /**
     * 모집이 마감될 때 아직 검토 중인 지원서를 전부 거절한다. 거절한 개수를 돌려준다.
     * 방금 승인한 지원서는 이미 APPROVED라서 PENDING 조회에 안 걸린다.
     */
    private int rejectRemainingPending(Long projectId) {
        List<Application> pending = applicationRepository.findByProject_IdAndStatus(projectId, ApplicationStatus.PENDING);
        pending.forEach(Application::reject);
        return pending.size();
    }

    private void validateApplicable(Project project, Long userId) {
        if (project.isLeader(userId)) {
            throw new ApplyException(ApplyErrorCode.OWN_PROJECT);   // 내 프로젝트 → 400
        }
        // 마감일이 지났는데 자정 마감 작업(2주차)이 아직 안 돈 경우도 막는다. 마감일 당일까지는 지원 가능
        boolean deadlinePassed = project.getDeadline().isBefore(LocalDate.now(clock));
        if (project.getStatus() != ProjectStatus.RECRUITING || deadlinePassed) {
            throw new ApplyException(ApplyErrorCode.PROJECT_NOT_RECRUITING);    // // 마감 → 409
        }
    }

    /** 보유 기술이 하나도 없으면 매칭 점수를 낼 수 없어서 지원을 막는다 (C-2 완료 기준 "기술 0개 400") */
    private void validateHasSkills(Long userId) {
        User applicant = userRepository.findById(userId)
                .orElseThrow(() -> new ApplyException(ApplyErrorCode.APPLICANT_NOT_FOUND));
        if (applicant.getSkills().isEmpty()) { // skills는 LAZY라 여기서 SELECT 한 번 더 나감 (트랜잭션 안이라 OK)
            throw new ApplyException(ApplyErrorCode.NO_SKILLS);
        }
    }

    /** 같은 프로젝트에 지원서가 이미 있을 때: 취소했던 것만 재지원 가능 */
    private Application reapply(Application existing, ProjectRole role, String motivation, LocalDateTime now) {
        switch (existing.getStatus()) {
            case PENDING, APPROVED -> throw new ApplyException(ApplyErrorCode.ALREADY_APPLIED); // 검토 중·승인됨 → 409
            case REJECTED -> throw new ApplyException(ApplyErrorCode.REJECTED_BEFORE);  // 거절됨 → 재지원 불가 409
            case CANCELED -> existing.reapply(role, motivation, now);   // 취소했던 것만 재지원
        }
        return existing;
    }

    /**
     * 무결성 오류가 중복 지원(유니크 제약 위반)인지 판별한다.
     * static + private 아님: 테스트에서 예외를 직접 만들어 넣어 확인하려고 (같은 패키지에서만 보임)
     */
    static boolean isDuplicateApplication(DataIntegrityViolationException e) {
        Throwable cause = e;
        while (cause != null) {  // 스프링 예외 → Hibernate 예외 → DB 예외처럼 겹겹이 감싸져 있어서 끝까지 따라감
            if (cause instanceof ConstraintViolationException cve  // Hibernate 예외면 cve라는 이름으로 바로 꺼내 씀 (패턴 매칭)
                    && cve.getConstraintName() != null             // 어떤 제약인지 모를 때도 있음
                    && cve.getConstraintName().toLowerCase().contains(Application.UNIQUE_APPLICANT)) {
                // MySQL은 "application.uk_..."처럼 테이블명을 붙이고, H2는 대문자로 줄 수 있어서 소문자 + contains로 비교
                return true;
            }
            cause = cause.getCause();  // 한 겹 벗겨서 안쪽 원인으로
        }
        return false;  // 끝까지 봤는데 우리 유니크 제약이 아님
    }
}
