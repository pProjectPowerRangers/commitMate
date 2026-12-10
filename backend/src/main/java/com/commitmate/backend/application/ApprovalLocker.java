package com.commitmate.backend.application;

import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRole;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Comparator;

/**
 * 승인 직전에 거는 락 (C-6). 어떤 방식인지는 {@link ApprovalLockMode} 참고.
 *
 * <p>왜 필요한가: 다른 역할의 마지막 자리 두 개를 동시에 승인하면, 두 트랜잭션이 각자 "다른 역할은 아직 비었네"라는
 * 옛 상태를 보고 isAllRolesFull()을 false로 판단한다. 서로 다른 역할 행을 고치니 역할의 @Version도 충돌하지 않는다.
 * → 정원은 다 찼는데 프로젝트가 모집 중으로 남고, 남은 지원서도 "검토 중"으로 남는다 (MySQL 30회 중 30회 재현).
 */
@Component
public class ApprovalLocker {

    private final EntityManager em;
    private final ApprovalLockMode mode;

    public ApprovalLocker(EntityManager em,
                          @Value("${commitmate.approval.lock-mode:PESSIMISTIC}") ApprovalLockMode mode) {   // yml 설정값을 읽어서 mode에 넣음. 설정이 없으면 : 뒤의 PESSIMISTIC이 기본값.
        this.em = em;
        this.mode = mode;
    }

    public ApprovalLockMode mode() {
        return mode;
    }       // 지금 방식을 알려줌.

    /** 낙관적 락만 충돌 시 재시도한다. 비관적 락은 줄을 서니까 충돌 자체가 없다 */
    public boolean retriesOnConflict() {    // 충돌하면 다시 시도할지를 ApplicationService에 알려줌.
        return mode == ApprovalLockMode.OPTIMISTIC;
    }

    /**
     * 승인 검사(모집 중인가, PENDING인가, 빈자리가 있나)보다 먼저 부른다.
     * 비관적 락은 잠근 뒤의 최신 값으로 검사해야 의미가 있기 때문.
     */
    public void lockForApproval(Project project, Application application) {
        switch (mode) {
            case NONE -> { }    // 빈 괄호 { } = 아무것도 안 함
            case OPTIMISTIC -> project.getRoles().stream()
                    .sorted(Comparator.comparing(ProjectRole::getId))
                    // 커밋 때 "UPDATE project_role SET version = v+1 WHERE id = ? AND version = v"를 역할마다 보낸다.
                    // 같은 프로젝트의 다른 승인이 먼저 커밋했으면 version이 달라서 0줄 → 낙관적 락 예외 → 서비스가 재시도
                    .forEach(role -> em.lock(role, LockModeType.OPTIMISTIC_FORCE_INCREMENT));
            case PESSIMISTIC -> {
                // 0) 이 트랜잭션에서 이미 바꾼 값이 있으면 먼저 DB로 보낸다. refresh는 DB 값으로 덮어써서, 안 보낸 변경은 사라지기 때문
                em.flush();
                // 1) 프로젝트 행을 SELECT ... FOR UPDATE로 잠근다: 같은 프로젝트 승인은 여기서 한 줄로 선다 (앞사람이 커밋할 때까지 대기)
                //    em.refresh(project, PESSIMISTIC_WRITE)는 Hibernate가 FOR UPDATE 없이 읽어서(MySQL에서 확인) 쿼리로 직접 잠근다
                em.createQuery("select p.id from Project p where p.id = :id", Long.class)
                        .setParameter("id", project.getId())
                        .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                        .getSingleResult();
                // 2) 잠금을 기다리는 동안 앞사람이 바꾼 값(프로젝트 상태·충원 수·지원서 상태)을 다시 읽는다.
                //    승인 트랜잭션은 READ COMMITTED라서(ApplicationService) 평범한 SELECT도 "지금까지 커밋된 최신 값"을 본다.
                em.refresh(project);
                project.getRoles().forEach(em::refresh);
                em.refresh(application);
            }
        }
    }
}
