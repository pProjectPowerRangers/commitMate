package com.commitmate.backend.payment;

import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.payment.dto.PaymentConfirmRequest;
import com.commitmate.backend.payment.dto.PaymentConfirmResponse;
import com.commitmate.backend.payment.dto.PaymentHistoryResponse;
import com.commitmate.backend.payment.dto.PaymentOrderResponse;
import com.commitmate.backend.payment.toss.TossConfirmResponse;
import com.commitmate.backend.payment.toss.TossPaymentsClient;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.TeamService;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

/**
 * 결제 서비스 테스트 (A-7). H2 + 진짜 저장소, 토스 서버만 가짜(Mockito).
 *
 * <p>@Transactional(NOT_SUPPORTED): 실제처럼 단계(찜 → 토스 → 완료)마다 트랜잭션이 따로 커밋돼야
 * "반영에 실패하면 롤백되는지"를 확인할 수 있다. 대신 만든 데이터는 @AfterEach에서 지운다.
 * "지금"은 2026-12-14 12:00(서울)로 고정한다.
 */
@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, PaymentService.class, PaymentConfirmService.class,
        ProjectService.class, SkillService.class, TeamService.class, PaymentServiceTest.FixedClock.class})
@DisplayName("결제: 주문·승인·실패·내역 (A-7)")
class PaymentServiceTest {

    static final Long LEADER = 1000L;
    static final Long OTHER = 2000L;
    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 12, 0);
    static final String PAYMENT_KEY = "test-payment-key";
    static final String APPROVED_AT = "2026-12-14T12:00:00+09:00";

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW.atZone(TimeConfig.SEOUL).toInstant(), TimeConfig.SEOUL);
        }
    }

    @Autowired
    PaymentService paymentService;
    @Autowired
    PaymentConfirmService paymentConfirmService;
    @Autowired
    PaymentRepository paymentRepository;
    @Autowired
    ProjectRepository projectRepository;
    @MockitoBean
    TossPaymentsClient tossPaymentsClient; // 진짜 토스 대신 가짜. 응답은 테스트마다 정한다

    Long projectId;

    @BeforeEach
    void setUp() {
        projectId = saveProject();
    }

    @AfterEach
    void tearDown() {
        paymentRepository.deleteAll();
        projectRepository.deleteAll();
    }

    // ===== 주문 =====

    @Test
    @DisplayName("팀장이 주문하면 서버 가격(9,900원)으로 READY 주문이 생긴다")
    void createOrder() {
        PaymentOrderResponse order = paymentService.createOrder(LEADER, projectId);

        assertThat(order.amount()).isEqualTo(PaymentPolicy.BOOST_PRICE);
        assertThat(statusOf(order.orderId())).isEqualTo(PaymentStatus.READY);
    }

    @Test
    @DisplayName("팀장이 아니면 주문할 수 없다 (PAY_001)")
    void createOrder_notLeader() {
        assertPaymentError(() -> paymentService.createOrder(OTHER, projectId), PaymentErrorCode.NOT_PROJECT_LEADER);
    }

    @Test
    @DisplayName("모집이 끝난 공고는 주문할 수 없다 (PAY_005)")
    void createOrder_notRecruiting() {
        Project project = projectRepository.findById(projectId).orElseThrow();
        project.close();
        projectRepository.save(project);

        assertPaymentError(() -> paymentService.createOrder(LEADER, projectId), PaymentErrorCode.NOT_RECRUITING);
    }

    // ===== 승인 =====

    @Test
    @DisplayName("승인 성공: DONE이 되고 공고가 지금부터 7일 동안 위에 고정된다")
    void confirm_success() {
        String orderId = order();
        tossApproves();

        PaymentConfirmResponse result = confirm(orderId, PaymentPolicy.BOOST_PRICE);

        assertThat(result.status()).isEqualTo(PaymentStatus.DONE);
        assertThat(result.boostedUntil()).isEqualTo(NOW.plusDays(7));
    }

    @Test
    @DisplayName("같은 주문으로 승인 요청이 두 번 와도 토스 승인은 한 번만 부르고 기간도 한 번만 는다")
    void confirm_twice() {
        String orderId = order();
        tossApproves();

        confirm(orderId, PaymentPolicy.BOOST_PRICE);
        PaymentConfirmResponse second = confirm(orderId, PaymentPolicy.BOOST_PRICE);

        assertThat(second.status()).isEqualTo(PaymentStatus.DONE);
        assertThat(second.boostedUntil()).isEqualTo(NOW.plusDays(7));
        verify(tossPaymentsClient, times(1)).confirm(anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("이미 부스트 중이면 남은 기간 뒤에 7일을 이어 붙인다")
    void confirm_extendBoost() {
        tossApproves();

        confirm(order(), PaymentPolicy.BOOST_PRICE);
        PaymentConfirmResponse second = confirm(order(), PaymentPolicy.BOOST_PRICE);

        assertThat(second.boostedUntil()).isEqualTo(NOW.plusDays(14));
    }

    @Test
    @DisplayName("금액이 주문과 다르면 토스를 부르지 않고 PAY_003, 주문은 READY 그대로")
    void confirm_amountMismatch() {
        String orderId = order();

        assertPaymentError(() -> confirm(orderId, 100), PaymentErrorCode.AMOUNT_MISMATCH);

        assertThat(statusOf(orderId)).isEqualTo(PaymentStatus.READY);
        verify(tossPaymentsClient, never()).confirm(anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("남의 주문은 승인할 수 없다 (PAY_008)")
    void confirm_notOwner() {
        String orderId = order();
        PaymentConfirmRequest request = new PaymentConfirmRequest(PAYMENT_KEY, orderId, PaymentPolicy.BOOST_PRICE);

        assertPaymentError(() -> paymentConfirmService.confirm(OTHER, request), PaymentErrorCode.NOT_ORDER_OWNER);
    }

    @Test
    @DisplayName("토스가 거절하면 FAILED로 남고 결제 취소는 부르지 않는다 (PAY_006)")
    void confirm_rejected() {
        String orderId = order();
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyInt()))
                .willThrow(new PaymentException(PaymentErrorCode.CONFIRM_REJECTED, "카드 한도 초과"));

        assertPaymentError(() -> confirm(orderId, PaymentPolicy.BOOST_PRICE), PaymentErrorCode.CONFIRM_REJECTED);

        assertThat(statusOf(orderId)).isEqualTo(PaymentStatus.FAILED);
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString());
    }

    @Test
    @DisplayName("토스 응답이 없으면 결제 취소를 시도하고, 취소되면 CANCELED (PAY_007)")
    void confirm_noResponse_canceled() {
        String orderId = order();
        tossNoResponse();
        given(tossPaymentsClient.cancel(anyString(), anyString())).willReturn(true);

        assertPaymentError(() -> confirm(orderId, PaymentPolicy.BOOST_PRICE), PaymentErrorCode.TOSS_UNAVAILABLE);

        assertThat(statusOf(orderId)).isEqualTo(PaymentStatus.CANCELED);
    }

    @Test
    @DisplayName("토스 응답이 없고 취소도 실패하면 IN_PROGRESS로 남긴다 (확인 필요)")
    void confirm_noResponse_cancelFailed() {
        String orderId = order();
        tossNoResponse();
        given(tossPaymentsClient.cancel(anyString(), anyString())).willReturn(false);

        assertPaymentError(() -> confirm(orderId, PaymentPolicy.BOOST_PRICE), PaymentErrorCode.TOSS_UNAVAILABLE);

        assertThat(statusOf(orderId)).isEqualTo(PaymentStatus.IN_PROGRESS);
    }

    @Test
    @DisplayName("토스 승인 중에 공고가 삭제돼 DB 반영이 실패하면 토스 결제를 취소하고 CANCELED (PAY_009)")
    void confirm_applyFailed() {
        String orderId = order();
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyInt()))
                .willAnswer(call -> {
                    projectRepository.deleteById(projectId); // 토스가 승인하는 사이에 공고가 지워짐
                    return doneResponse();
                });
        given(tossPaymentsClient.cancel(anyString(), anyString())).willReturn(true);

        assertPaymentError(() -> confirm(orderId, PaymentPolicy.BOOST_PRICE), PaymentErrorCode.APPLY_FAILED);

        assertThat(statusOf(orderId)).isEqualTo(PaymentStatus.CANCELED); // DONE으로 바뀐 것까지 롤백됨
        verify(tossPaymentsClient, times(1)).cancel(anyString(), anyString());
    }


    @Test
    @DisplayName("결제창에 있는 사이에 공고가 마감되면 토스를 부르지 않고 PAY_005, 주문은 READY 그대로")
    void confirm_closedBeforeConfirm() {
        String orderId = order();
        closeProject();

        assertPaymentError(() -> confirm(orderId, PaymentPolicy.BOOST_PRICE), PaymentErrorCode.NOT_RECRUITING);

        assertThat(statusOf(orderId)).isEqualTo(PaymentStatus.READY);
        verify(tossPaymentsClient, never()).confirm(anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("토스 승인 중에 공고가 마감되면 부스트를 주지 않고 토스 결제를 취소한다 (PAY_009)")
    void confirm_closedDuringToss() {
        String orderId = order();
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyInt()))
                .willAnswer(call -> {
                    closeProject(); // 토스가 승인하는 사이에 정원이 차서 마감됨
                    return doneResponse();
                });
        given(tossPaymentsClient.cancel(anyString(), anyString())).willReturn(true);

        assertPaymentError(() -> confirm(orderId, PaymentPolicy.BOOST_PRICE), PaymentErrorCode.APPLY_FAILED);

        assertThat(statusOf(orderId)).isEqualTo(PaymentStatus.CANCELED);
        assertThat(projectRepository.findById(projectId).orElseThrow().getBoostedUntil()).isNull();
    }

    @Test
    @DisplayName("토스 응답이 DONE이 아니면(입금 대기 등) 부스트를 주지 않고 결제를 취소한다 (PAY_006)")
    void confirm_notDone() {
        String orderId = order();
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyInt()))
                .willReturn(new TossConfirmResponse(PAYMENT_KEY, "any", "WAITING_FOR_DEPOSIT",
                        PaymentPolicy.BOOST_PRICE, APPROVED_AT));
        given(tossPaymentsClient.cancel(anyString(), anyString())).willReturn(true);

        assertPaymentError(() -> confirm(orderId, PaymentPolicy.BOOST_PRICE), PaymentErrorCode.CONFIRM_REJECTED);

        assertThat(statusOf(orderId)).isEqualTo(PaymentStatus.CANCELED);
        assertThat(projectRepository.findById(projectId).orElseThrow().getBoostedUntil()).isNull();
    }

    @Test
    @DisplayName("결제가 끝난 뒤 공고가 마감돼도, 같은 승인 요청이 다시 오면 성공으로 답한다 (새로고침·재시도)")
    void confirm_doneThenClosed() {
        String orderId = order();
        tossApproves();
        confirm(orderId, PaymentPolicy.BOOST_PRICE);
        closeProject();

        PaymentConfirmResponse again = confirm(orderId, PaymentPolicy.BOOST_PRICE);

        assertThat(again.status()).isEqualTo(PaymentStatus.DONE);
        verify(tossPaymentsClient, times(1)).confirm(anyString(), anyString(), anyInt());
    }

    // ===== 결제창 실패·취소 =====

    @Test
    @DisplayName("결제창에서 사용자가 취소하면 CANCELED")
    void recordFail_userCanceled() {
        String orderId = order();

        paymentService.recordFail(LEADER, orderId, "PAY_PROCESS_CANCELED");

        assertThat(statusOf(orderId)).isEqualTo(PaymentStatus.CANCELED);
    }

    @Test
    @DisplayName("PC에서 결제창을 닫으면(USER_CANCEL) CANCELED")
    void recordFail_windowClosed() {
        String orderId = order();

        paymentService.recordFail(LEADER, orderId, "USER_CANCEL");

        assertThat(statusOf(orderId)).isEqualTo(PaymentStatus.CANCELED);
    }

    @Test
    @DisplayName("결제창에서 그 밖의 이유로 실패하면 FAILED")
    void recordFail_failed() {
        String orderId = order();

        paymentService.recordFail(LEADER, orderId, "PAY_PROCESS_ABORTED");

        assertThat(statusOf(orderId)).isEqualTo(PaymentStatus.FAILED);
    }

    // ===== 결제 내역 =====

    @Test
    @DisplayName("결제 내역에는 READY가 빠지고 공고 제목이 붙는다")
    void myPayments() {
        tossApproves();
        String doneOrderId = order();
        confirm(doneOrderId, PaymentPolicy.BOOST_PRICE);
        order(); // 주문만 만든 READY

        List<PaymentHistoryResponse> history = paymentService.getMyPayments(LEADER);

        assertThat(history).hasSize(1);
        assertThat(history.get(0).orderId()).isEqualTo(doneOrderId);
        assertThat(history.get(0).projectTitle()).isEqualTo("CommitMate");
    }

    // ===== 도우미 =====

    private Long saveProject() {
        LocalDate deadline = NOW.toLocalDate().plusDays(7);
        Project project = Project.builder()
                .leaderId(LEADER)
                .title("CommitMate")
                .description("팀 빌딩 서비스")
                .fields(Set.of(ProjectField.WEB))
                .deadline(deadline)
                .startDate(deadline.plusDays(1))
                .endDate(deadline.plusDays(30))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        return projectRepository.save(project).getId();
    }


    // 공고를 마감 상태(CLOSED)로 바꾼다
    private void closeProject() {
        Project project = projectRepository.findById(projectId).orElseThrow();
        project.close();
        projectRepository.save(project);
    }

    private String order() {
        return paymentService.createOrder(LEADER, projectId).orderId();
    }

    private PaymentConfirmResponse confirm(String orderId, int amount) {
        return paymentConfirmService.confirm(LEADER, new PaymentConfirmRequest(PAYMENT_KEY, orderId, amount));
    }

    // 가짜 토스: 승인 성공
    private void tossApproves() {
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyInt())).willReturn(doneResponse());
    }

    // 토스 승인 성공 응답 (카드 결제는 승인되면 바로 DONE)
    private TossConfirmResponse doneResponse() {
        return new TossConfirmResponse(PAYMENT_KEY, "any", "DONE", PaymentPolicy.BOOST_PRICE, APPROVED_AT);
    }

    // 가짜 토스: 타임아웃 등으로 응답 없음
    private void tossNoResponse() {
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyInt()))
                .willThrow(new PaymentException(PaymentErrorCode.TOSS_UNAVAILABLE));
    }

    private PaymentStatus statusOf(String orderId) {
        return paymentRepository.findByOrderId(orderId).orElseThrow().getStatus();
    }

    // 결제 예외가 나고, 에러 코드가 expected인지 확인한다
    private void assertPaymentError(ThrowingCallable call, PaymentErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(PaymentException.class)
                .extracting("errorCode").isEqualTo(expected);
    }
}