package com.commitmate.backend.application.concurrency;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/** 낙관적 락: 승인마다 프로젝트의 모든 역할 버전을 올리고, 충돌하면 최대 3번까지 다시 시도 */
@TestPropertySource(properties = "commitmate.approval.lock-mode=OPTIMISTIC")
@DisplayName("C-6 낙관적 락")
class ApprovalOptimisticLockTest extends ApprovalConcurrencyTestBase {

    @Test @DisplayName("10스레드 동시 승인 20판: 정원 초과·마감 누락·PENDING 남음 0")
    void optimistic() throws Exception {
        Summary s = runAll("OPTIMISTIC");
        assertThat(s.overfilled).isZero();
        assertThat(s.notClosed).isZero();
        assertThat(s.pendingLeft).isZero();
    }

    @Test @DisplayName("다른 역할 마지막 자리 2개 동시 승인 30판: 마감 누락 0")
    void twoRoles() throws Exception {
        assertThat(raceTwoRoles("OPTIMISTIC")).isZero();
    }
}
