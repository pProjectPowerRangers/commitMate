package com.commitmate.backend.payment;

import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.payment.dto.PaymentConfirmRequest;
import com.commitmate.backend.payment.dto.PaymentConfirmResponse;
import com.commitmate.backend.payment.toss.TossConfirmResponse;
import com.commitmate.backend.payment.toss.TossPaymentsClient;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;

// 일부러 @Transactional을 붙이지 않는다: 토스를 부르는 동안 DB 트랜잭션(커넥션·잠금)을 잡지 않기 위해
@Service
public class PaymentConfirmService {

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
                }
                // PAY_007(응답 없음)은 IN_PROGRESS로 그대로 둔다 → 5단계에서 처리
                throw e;
            }
            // TODO(5단계): 여기서 실패하면 토스는 승인됐는데 DB는 IN_PROGRESS → 토스 결제 취소로 되돌린다
            paymentService.complete(orderId, toss.paymentKey(), toSeoulTime(toss.approvedAt()));
        }
        return paymentService.getConfirmResult(orderId);
    }

    // 토스 시각 "2026-12-14T15:30:00+09:00" → 서울 기준 LocalDateTime
    private LocalDateTime toSeoulTime(String approvedAt) {
        return OffsetDateTime.parse(approvedAt).atZoneSameInstant(TimeConfig.SEOUL).toLocalDateTime();
    }
}