package com.commitmate.backend.payment;

import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.payment.dto.PaymentConfirmRequest;
import com.commitmate.backend.payment.dto.PaymentConfirmResponse;
import com.commitmate.backend.payment.toss.TossConfirmResponse;
import com.commitmate.backend.payment.toss.TossPaymentsClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;

// 일부러 @Transactional을 붙이지 않는다: 토스를 부르는 동안 DB 트랜잭션(커넥션·잠금)을 잡지 않기 위해
@Service
public class PaymentConfirmService {
    private static final Logger log = LoggerFactory.getLogger(PaymentConfirmService.class);
    private static final String ROLLBACK_REASON = "상단 노출 반영 실패로 자동 취소";
    private final PaymentService paymentService;
    private final TossPaymentsClient tossPaymentsClient;

    public PaymentConfirmService(PaymentService paymentService, TossPaymentsClient tossPaymentsClient) {
        this.paymentService = paymentService;
        this.tossPaymentsClient = tossPaymentsClient;
    }

    /**
     * 결제 승인 전체 흐름: ① 찜(트랜잭션) → ② 토스 승인(트랜잭션 밖) → ③ DONE + 부스트(트랜잭션).
     */
    public PaymentConfirmResponse confirm(Long userId, PaymentConfirmRequest request) {
        String orderId = request.orderId();
        boolean needToss = paymentService.startConfirm(userId, orderId, request.amount());

        if (needToss) {
            TossConfirmResponse toss;
            try {
                toss = tossPaymentsClient.confirm(request.paymentKey(), orderId, request.amount());
            } catch (PaymentException e) {
                if (e.getErrorCode() == PaymentErrorCode.CONFIRM_REJECTED) {
                    paymentService.markFailed(orderId);
                } else {
                    rollbackPayment(orderId, request.paymentKey());
                }
                throw e;
            }

            // 카드는 승인되면 바로 DONE. 다른 상태(예: 가상계좌 입금 대기)면 부스트를 주지 않고 결제를 되돌린다
            if (!"DONE".equals(toss.status())) {
                log.warn("토스 승인 응답이 DONE이 아님 orderId={} status={}", orderId, toss.status());
                rollbackPayment(orderId, toss.paymentKey());
                throw new PaymentException(PaymentErrorCode.CONFIRM_REJECTED, "결제가 완료되지 않았습니다. (" + toss.status() + ")");
            }

            try {
                paymentService.complete(orderId, toss.paymentKey(), toSeoulTime(toss.approvedAt()));
            } catch (RuntimeException e) {
                log.error("결제 승인 후 DB 반영 실패 orderId={}", orderId, e);
                rollbackPayment(orderId, toss.paymentKey());
                throw new PaymentException(PaymentErrorCode.APPLY_FAILED);
            }
        }
        return paymentService.getConfirmResult(orderId);
    }

    private void rollbackPayment(String orderId, String paymentKey) {
        if (tossPaymentsClient.cancel(paymentKey, ROLLBACK_REASON)) {
            paymentService.markCanceled(orderId);
        } else {
            log.error("[확인 필요] 결제 취소 실패. 토스 개발자센터에서 직접 확인 orderId={} paymentKey={}", orderId, paymentKey);
        }
    }

    // 토스 시각 "2026-12-14T15:30:00+09:00" → 서울 기준 LocalDateTime
    private LocalDateTime toSeoulTime(String approvedAt) {
        return OffsetDateTime.parse(approvedAt).atZoneSameInstant(TimeConfig.SEOUL).toLocalDateTime();
    }
}