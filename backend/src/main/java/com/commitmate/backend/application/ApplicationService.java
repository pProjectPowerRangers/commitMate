package com.commitmate.backend.application;

import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.application.dto.ApplicationDecisionResponse;
import com.commitmate.backend.application.dto.ApplicationResponse;
import com.commitmate.backend.application.dto.MyApplicationResponse;
import com.commitmate.backend.global.exception.BusinessException;
import com.commitmate.backend.global.exception.ErrorCode;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRole;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.ProjectErrorCode;
import com.commitmate.backend.project.ProjectException;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.team.TeamErrorCode;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 지원하기·지원 취소 (C-2), 승인·거절 (C-3).
 *
 * <p>역할 나누기: "프로젝트를 봐야 알 수 있는 규칙"(내 프로젝트, 마감, 역할)은 여기서,
 * "지원서 혼자 알 수 있는 규칙"(상태 전이, 동기 500자)은 Application 엔티티에서 검사한다.
 */
@Service
@Transactional(readOnly = true) // 클래스의 모든 메서드 기본값을 "읽기 전용 트랜잭션"으로
public class ApplicationService {

    private final ApplicationRepository applicationRepository;  // 지원서 조회&저장
    private final ProjectService projectService; // B-1의 "다른 모듈이 프로젝트가 필요할 때 쓰는 입구"
    private final UserRepository userRepository;  // A의 사용자 (#59). 보유 기술 확인용
    private final TeamService teamService;  // B-1 팀 모듈의 입구. 승인된 지원자를 팀원으로 넣을 때 (C-3)
    private final Clock clock;  // 서울 시간 기준 현재 시각 (TimeConfig). 서버가 UTC여도 날짜가 안 밀림
    private final ApprovalLocker approvalLocker;    // C-6 승인 동시성 (낙관적·비관적 락 선택)
    private final TransactionTemplate approveTransaction;  // C-6 승인 한 번 = 트랜잭션 하나 (READ COMMITTED, 재시도마다 새로)
    private final ApplicationEventPublisher eventPublisher;  // C-8 지원·승인·거절 이벤트 → 알림(D-9)이 커밋 뒤에 받음
    private final MeterRegistry meterRegistry;  // 승인 409 원인별 지표 (#136 모니터링 후속). /actuator/prometheus로 나간다

    /** 승인 409를 원인(에러 코드)별로 센다. Prometheus 이름: commitmate_approval_conflicts_total{reason, lock_mode} */
    static final String CONFLICT_METRIC = "commitmate.approval.conflicts";
    /** 낙관적 락 충돌로 다시 시도한 횟수. 비관적 락(기본값)이면 항상 0. Prometheus: commitmate_approval_retries_total{lock_mode} */
    static final String RETRY_METRIC = "commitmate.approval.retries";

    /** 낙관적 락 충돌 시 최대 시도 횟수 (첫 시도 포함) */
    static final int MAX_APPROVE_ATTEMPTS = 3;

    public ApplicationService(ApplicationRepository applicationRepository, ProjectService projectService,
                              UserRepository userRepository, TeamService teamService, Clock clock,
                              ApprovalLocker approvalLocker, PlatformTransactionManager transactionManager,
                              ApplicationEventPublisher eventPublisher, ObjectProvider<MeterRegistry> meterRegistry) {
        this.applicationRepository = applicationRepository;
        this.projectService = projectService;
        this.userRepository = userRepository;
        this.teamService = teamService;
        this.clock = clock;
        this.approvalLocker = approvalLocker;
        this.eventPublisher = eventPublisher;
        // 실제 서버에는 Actuator가 만든 레지스트리가 있다. @DataJpaTest처럼 없는 테스트에서는 메모리용으로 대신해서
        // 이 서비스를 @Import하는 기존 테스트를 고치지 않아도 된다.
        this.meterRegistry = meterRegistry.getIfAvailable(SimpleMeterRegistry::new);
        // 승인 409가 날 수 있는 원인과 재시도 지표를 서버가 뜰 때 0으로 미리 만들어 둔다. 이유 두 가지:
        // 1) 한 번도 안 일어나면 지표가 아예 없어서 그래프가 "데이터 없음"인데, 보여 주고 싶은 건 "비관적 락이라 0번"
        // 2) 처음 생긴 지표의 첫 증가는 Prometheus increase()가 놓친다 (로컬 확인: APPLY_008 30번 중 28번만 보임)
        String lockMode = approvalLocker.mode().name();
        this.meterRegistry.counter(RETRY_METRIC, "lock_mode", lockMode);
        for (ErrorCode code : List.<ErrorCode>of(ApplyErrorCode.PROJECT_NOT_RECRUITING, ApplyErrorCode.APPLICATION_NOT_PENDING,
                ApplyErrorCode.CONCURRENT_UPDATE, ProjectErrorCode.ROLE_FULL, TeamErrorCode.ALREADY_MEMBER)) {
            this.meterRegistry.counter(CONFLICT_METRIC, "reason", code.getCode(), "lock_mode", lockMode);
        }
        this.approveTransaction = new TransactionTemplate(transactionManager);
        // MySQL 기본(REPEATABLE READ)은 트랜잭션에서 처음 읽은 순간의 스냅샷을 계속 보여 줘서,
        // 비관적 락을 기다린 뒤에도 앞사람이 커밋한 충원 수가 안 보인다 → 승인만 READ COMMITTED로 연다 (C-6)
        this.approveTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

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
        // C-8: 저장이 성공한 뒤에 발행. 새 지원·재지원 모두 위 saveAndFlush를 지나므로 여기 한 곳이면 둘 다 알림이 간다.
        // 이 뒤에 예외가 나서 롤백되면 AFTER_COMMIT 리스너는 이 이벤트를 받지 않는다.
        eventPublisher.publishEvent(ApplicationEvents.submitted(application));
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
            throw new ApplyException(ApplyErrorCode.NOT_APPLICANT);     // 2. 남의 것이면 403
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
     * <p>동시 승인 (C-6): 같은 프로젝트의 승인끼리 부딪히지 않게 {@link ApprovalLocker}가 락을 건다.
     * 낙관적 락 모드면 충돌한 쪽을 새 트랜잭션으로 최대 {@value #MAX_APPROVE_ATTEMPTS}번까지 다시 시도하고,
     * 그래도 충돌하면 409 APPLY_009. 비관적 락 모드는 줄을 서서 차례대로 처리되어 재시도가 없다.
     *
     * @throws ApplyException 지원서 없음 404, 팀장 아님 403, 모집 중 아님 409
     * @throws InvalidApplicationStateException PENDING이 아니면 (APPLY_008 409)
     * @throws ProjectException 역할 정원 참 (PROJECT_008 409)
     */
    // SUPPORTS: 바깥 트랜잭션이 있으면(테스트) 거기에 합류, 없으면(실제 요청) 트랜잭션 없이 시작해서
    // 아래 approveTransaction이 시도마다 새 트랜잭션을 연다. 낙관적 락 예외는 커밋 때 나므로 트랜잭션 밖에서 잡아야 재시도할 수 있다.
    @Transactional(propagation = Propagation.SUPPORTS)
    public ApplicationDecisionResponse approve(Long leaderId, Long applicationId) {
        for (int attempt = 1; ; attempt++) {
            try {
                return approveTransaction.execute(status -> approveOnce(leaderId, applicationId));
            } catch (ConcurrencyFailureException e) {
                // 낙관적 락 충돌(버전 불일치)과 DB 데드락(MySQL에서 역할 행 두 개를 서로 다른 순서로 고칠 때)을 같이 받는다
                if (!approvalLocker.retriesOnConflict() || attempt >= MAX_APPROVE_ATTEMPTS) {
                    countConflict(ApplyErrorCode.CONCURRENT_UPDATE);    // 지표: 재시도해도 못 이긴 락 충돌
                    throw asConflict(e);    // ApplicationExceptionHandler가 409 APPLY_009로 바꾼다
                }
                meterRegistry.counter(RETRY_METRIC, "lock_mode", approvalLocker.mode().name()).increment();  // 지표: 재시도 1번
                backoff(attempt);
            } catch (BusinessException e) {
                // 정원 참(PROJECT_008)·이미 처리됨(APPLY_008)·모집 마감(APPLY_003)·이미 팀원(TEAM_001) 같은 409만 센다.
                // 404·403은 "동시에 부딪힘"이 아니라 잘못된 요청이라 이 지표에 넣지 않는다. 예외는 그대로 다시 던진다.
                if (e.getErrorCode().getStatus() == HttpStatus.CONFLICT) {
                    countConflict(e.getErrorCode());
                }
                throw e;
            }
        }
    }

    /** 승인 409 한 건을 원인(에러 코드)별로 센다. 태그 값은 에러 코드·락 모드라 종류가 몇 개뿐이다 (지표가 무한히 늘지 않음) */
    private void countConflict(ErrorCode errorCode) {
        meterRegistry.counter(CONFLICT_METRIC,
                "reason", errorCode.getCode(),
                "lock_mode", approvalLocker.mode().name()).increment();
    }

    /** 데드락 등 다른 동시성 예외도 사용자에겐 같은 409 APPLY_009("다른 요청이 먼저 처리됨")로 보이게 바꾼다 */
    private static ObjectOptimisticLockingFailureException asConflict(ConcurrencyFailureException e) {
        if (e instanceof ObjectOptimisticLockingFailureException optimistic) {
            return optimistic;
        }
        return new ObjectOptimisticLockingFailureException("승인 동시성 충돌: " + e.getMessage(), e);
    }

    /** 재시도 전 잠깐 쉰다. 같은 순간에 다시 부딪히지 않게 시간을 조금씩 흩뜨린다 (10~30ms × 시도 횟수) */
    private void backoff(int attempt) {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextLong(10, 31) * attempt);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 승인 한 번 (트랜잭션 하나). 아래가 전부 한 트랜잭션이라, 중간에 하나라도 실패하면 모두 롤백된다.
     * 순서는 {@link #approve} 설명과 같다.
     */
    private ApplicationDecisionResponse approveOnce(Long leaderId, Long applicationId) {
        // 검사 구역
        Application application = getApplicationAsLeader(leaderId, applicationId);  // 1. 없으면 404, 팀장 아니면 403
        Project project = application.getProject();
        approvalLocker.lockForApproval(project, application);   // C-6: 아래 검사는 잠근 뒤의 최신 값으로 한다
        if (project.getStatus() != ProjectStatus.RECRUITING) {  // 프로젝트가 모집 중(RECRUITING)인가?
            // 이미 마감·진행 중인 프로젝트에는 팀원을 더 넣지 않는다 (마감 때 남은 지원서도 이미 거절됨)
            throw new ApplyException(ApplyErrorCode.PROJECT_NOT_RECRUITING);
        }

        // 상태를 바꾸기 전에 "이미 처리됨 → 정원 참" 순서로 먼저 확인.
        // 순서가 거꾸로면, 이미 승인된 지원서를 다시 승인할 때(정원도 찼으면) "이미 처리됨" 대신 "정원 참"이 나감.
        // approve()·increaseFilled()도 같은 검사를 하지만, 여기서 막으면 아무것도 바꾸기 전에 끝나서 흐름이 읽기 쉬움.
        if (!application.isPending()) { // 지원서가 아직 PENDING인가?
            throw new InvalidApplicationStateException(application.getStatus(), "approve");  // APPLY_008 409
        }
        ProjectRole role = application.getRole();
        if (role.isFull()) {    // 지원한 역할에 빈자리가 있나?
            throw new ProjectException(ProjectErrorCode.ROLE_FULL);     // PROJECT_008 409
        }

        // 실행 구역
        application.approve();      // 2. PENDING → APPROVED (위에서 확인했지만 엔티티도 한 번 더 막음)
        role.increaseFilled();      // 3. 충원 수 +1 (ProjectRole @Version이 올라감 → 동시 승인 감지)
        teamService.addMember(project.getId(), application.getApplicantId(), role.getRole(),
                LocalDateTime.now(clock));  // 4. 팀원 추가 (cascade → INSERT)

        int autoRejected = 0;
        if (project.isAllRolesFull()) {     // 5. 마지막 자리였으면 모집 마감 (B-1 합의, 48d8263)
            project.close();
            autoRejected = rejectRemainingPending(project.getId());
        }
        // C-8: 반드시 여기(approveOnce, 시도마다 새 트랜잭션)에서 발행한다. approve()는 SUPPORTS라 본문에 트랜잭션이 없어서
        // 거기서 발행하면 AFTER_COMMIT 리스너가 에러 없이 버린다. 재시도 때 롤백된 시도의 이벤트도 같이 버려져서 알림은 1번만.
        eventPublisher.publishEvent(ApplicationEvents.approved(application));
        return ApplicationDecisionResponse.of(application, autoRejected);
        // save 호출 없음. JPA는 DB에서 꺼낸 객체를 지켜보다가 바뀐 걸 모아서 커밋 직전에 SQL로 보낸다.
        //  - application·role·project: 꺼낸 객체의 필드 변경 → UPDATE (변경 감지)
        //  - teamService.addMember: 꺼낸 팀에 새 팀원 추가 + cascade → INSERT
        // (새로 만든 객체만 save가 필요하다. 예: 위 apply()의 새 지원서 → saveAndFlush)
        // 커밋(확정)은 이 @Transactional 메서드가 끝날 때 한 번
    }

    /**
     * 팀장이 지원서를 거절한다 (C-3): PENDING → REJECTED. 거절된 사람은 이 프로젝트에 다시 지원할 수 없다(APPLY_006).
     *
     * <p>승인과 달리 모집 상태를 검사하지 않는다. 마감일 자동 마감(2주차 @Scheduled)이 close()만 부르면
     * PENDING 지원서가 남는데, 승인은 막혀 있으니 거절까지 막으면 지원자가 영원히 "검토 중"으로 남기 때문.
     *
     * <p>TODO(B 2주차 자동 마감, 태준): 자동 마감 때도 남은 PENDING을 같이 거절해 주세요
     * (C-3 승인의 rejectRemainingPending()과 같은 처리). 그러면 마감 후 PENDING이 남지 않으므로,
     * 그때 여기에도 "모집 중일 때만 거절" 검사를 넣을지 다시 정한다 (테스트 rejectAfterClosed도 같이).
     *
     * @throws ApplyException 지원서 없음 404, 팀장 아님 403
     * @throws InvalidApplicationStateException PENDING이 아니면 (APPLY_008 409)
     */
    @Transactional
    public ApplicationDecisionResponse reject(Long leaderId, Long applicationId) {  // 승인과 달리 모집 상태 검사가 없음.
        Application application = getApplicationAsLeader(leaderId, applicationId);  // 404 / 403
        application.reject();   // PENDING이 아니면 APPLY_008
        eventPublisher.publishEvent(ApplicationEvents.rejected(application, false));   // C-8: 팀장이 직접 거절
        return ApplicationDecisionResponse.of(application, 0);
    }   // 거절된 사람은 apply()의 REJECTED → REJECTED_BEFORE 규칙 때문에 다시 지원할 수 없음.

    /** 마이페이지 "내 지원 내역" (D-5). 취소·거절까지 전부, 최근 지원 먼저 */
    public List<MyApplicationResponse> getMyApplications(Long userId) {
        return applicationRepository.findByApplicantIdOrderByAppliedAtDescIdDesc(userId).stream()
                .map(application -> MyApplicationResponse.of(application, clock.getZone()))
                .toList();
    }

    /** 지원서를 찾고, 요청한 사람이 그 프로젝트의 팀장인지 확인한다 (승인·거절 공통) */
    private Application getApplicationAsLeader(Long leaderId, Long applicationId) {
        Application application = applicationRepository.findById(applicationId) // findById는 Optional → 없으면 404
                .orElseThrow(() -> new ApplyException(ApplyErrorCode.APPLICATION_NOT_FOUND));    // 404
        if (!application.getProject().isLeader(leaderId)) {     // 지원서에서 프로젝트를 따라가서(LAZY라 이때 SELECT) 팀장 id랑 비교
            throw new ApplyException(ApplyErrorCode.NOT_LEADER);    // 403
        }
        return application;
    }

    /**
     * 모집이 마감될 때 아직 검토 중인 지원서를 전부 거절한다. 거절한 개수를 돌려준다.
     *
     * <p>방금 승인한 지원서는 PENDING 조회에 안 걸린다. approve()는 메모리에서만 바뀌었지만,
     * JPA가 이 조회(findBy...)를 실행하기 직전에 모아 둔 UPDATE를 먼저 DB로 보내기 때문이다
     * (자동 flush, FlushMode.AUTO). 이게 없으면 방금 승인한 지원서도 목록에 섞여서
     * reject()에서 "APPROVED는 거절 불가" 예외가 난다. 테스트 lastSeatClosesProject가 이 동작을 확인한다.
     *
     * <p>2주차 자동 마감(B)에서도 같은 처리가 필요하다 → reject() 주석의 TODO 참고
     */
    private int rejectRemainingPending(Long projectId) {
        List<Application> pending = applicationRepository.findByProject_IdAndStatus(projectId, ApplicationStatus.PENDING);
        pending.forEach(application -> {        // 각 지원서에 reject() 호출. 0개면 forEach가 0번 돌고 0을 돌려줌 (List라서 가능).
            application.reject();
            // C-8: 모집 마감에 따른 일괄 거절 → bulkRejected = true ("모집이 마감됐어요" 문구). 지원서마다 1개
            eventPublisher.publishEvent(ApplicationEvents.rejected(application, true));
        });
        return pending.size();                  // 응답의 autoRejectedCount
    }

    private void validateApplicable(Project project, Long userId) {
        if (project.isLeader(userId)) {
            throw new ApplyException(ApplyErrorCode.OWN_PROJECT);   // 내 프로젝트 → 400
        }
        // 마감일이 지났는데 자정 마감 작업(2주차)이 아직 안 돈 경우도 막는다. 마감일 당일까지는 지원 가능
        boolean deadlinePassed = project.getDeadline().isBefore(LocalDate.now(clock));
        if (project.getStatus() != ProjectStatus.RECRUITING || deadlinePassed) {
            throw new ApplyException(ApplyErrorCode.PROJECT_NOT_RECRUITING);    // 마감 → 409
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
