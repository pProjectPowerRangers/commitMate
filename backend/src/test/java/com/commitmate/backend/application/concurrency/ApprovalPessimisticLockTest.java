package com.commitmate.backend.application.concurrency;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/** 비관적 락: 승인 시작 때 프로젝트 행을 FOR UPDATE로 잠가서 같은 프로젝트 승인을 한 줄로 세운다 */
@TestPropertySource(properties = "commitmate.approval.lock-mode=PESSIMISTIC")
@DisplayName("C-6 비관적 락")
class ApprovalPessimisticLockTest extends ApprovalConcurrencyTestBase {

    @Test @DisplayName("10스레드 동시 승인 20판: 정원 초과·마감 누락·PENDING 남음 0, 승인은 정확히 빈자리 수, 락 충돌 0")
    void pessimistic() throws Exception {
        Summary s = runAll("PESSIMISTIC");
        assertThat(s.overfilled).isZero();
        assertThat(s.notClosed).isZero();
        assertThat(s.pendingLeft).isZero();
        assertThat(s.wrongApproved).isZero();
        assertThat(s.count("APPLY_009")).isZero();
    }

    @Test @DisplayName("다른 역할 마지막 자리 2개 동시 승인 30판: 마감 누락 0")
    void twoRoles() throws Exception {
        assertThat(raceTwoRoles("PESSIMISTIC")).isZero();
    }
}
