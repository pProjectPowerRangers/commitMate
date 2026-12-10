package com.commitmate.backend.application.concurrency;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 기준선 (C-3 그대로, 추가 락 없음). 역할의 @Version 덕분에 정원 초과는 없지만,
 * 다른 역할 마지막 자리가 동시에 채워지면 "다 찼는데 모집 중" + "검토 중 남음"이 생긴다.
 * 동시성은 매번 결과가 달라서, 버그가 "몇 판" 나는지는 단정하지 않고 로그로만 남긴다 (CI가 흔들리지 않게).
 */
@TestPropertySource(properties = "commitmate.approval.lock-mode=NONE")
@DisplayName("C-6 기준선: 추가 락 없음")
class ApprovalNoLockTest extends ApprovalConcurrencyTestBase {

    @Test @DisplayName("10스레드 동시 승인 20판: 정원 초과는 없음 (@Version), 마감 누락은 로그로 확인")
    void baseline() throws Exception {
        Summary s = runAll("NONE");
        assertThat(s.overfilled).isZero();
    }

    @Test @DisplayName("다른 역할 마지막 자리 2개 동시 승인 30판: 마감 누락이 생기는지 로그로 확인 (버그 재현)")
    void twoRolesBaseline() throws Exception {
        raceTwoRoles("NONE");
    }
}
