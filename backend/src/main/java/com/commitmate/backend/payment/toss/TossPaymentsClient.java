package com.commitmate.backend.payment.toss;

import com.commitmate.backend.payment.PaymentErrorCode;
import com.commitmate.backend.payment.PaymentException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.Map;

@Component
public class TossPaymentsClient {

    private static final Logger log = LoggerFactory.getLogger(TossPaymentsClient.class);

    private final RestClient restClient;

    public TossPaymentsClient(@Value("${toss.secret-key}") String secretKey) {
        // 키가 비어 있어도 서버는 켜지게 두고, 시작 로그에 경고만 남긴다
        if (secretKey.isBlank()) {
            log.warn("toss.secret-key가 비어 있습니다. 결제 승인이 모두 실패합니다 (application-local.yml 또는 TOSS_SECRET_KEY 확인)");
        }

        SimpleClientHttpRequestFactory timeout = new SimpleClientHttpRequestFactory();
        timeout.setConnectTimeout(Duration.ofSeconds(3)); // 토스 서버에 연결될 때까지
        timeout.setReadTimeout(Duration.ofSeconds(30));   // 승인 결과를 기다리는 시간

        this.restClient = RestClient.builder()
                .baseUrl("https://api.tosspayments.com")
                .requestFactory(timeout)
                .defaultHeaders(headers -> headers.setBasicAuth(secretKey, "")) // 토스 규칙: 아이디 자리에 시크릿 키, 비밀번호는 비움
                .build();
    }

    /**
     * 토스에 결제 승인을 요청한다. DB 트랜잭션 밖에서만 부른다.
     * 토스가 거절하면 PAY_006, 응답을 못 받으면 PAY_007.
     */
    public TossConfirmResponse confirm(String paymentKey, String orderId, int amount) {
        try {
            return restClient.post()
                    .uri("/v1/payments/confirm")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("paymentKey", paymentKey, "orderId", orderId, "amount", amount))
                    .retrieve()
                    .body(TossConfirmResponse.class);
        } catch (HttpClientErrorException e) { // 토스가 "안 돼"라고 답함 (4xx)
            log.warn("토스 승인 거절 orderId={} body={}", orderId, e.getResponseBodyAsString());
            throw new PaymentException(PaymentErrorCode.CONFIRM_REJECTED, rejectMessage(e));
        } catch (RestClientException e) { // 답을 못 받음 → 토스에서는 승인됐을 수도 있음 (PaymentConfirmService가 결제 취소를 시도)
            log.error("토스 승인 응답 없음 orderId={}", orderId, e);
            throw new PaymentException(PaymentErrorCode.TOSS_UNAVAILABLE);
        }
    }

    public boolean cancel(String paymentKey, String reason) {
        try {
            restClient.post()
                    .uri("/v1/payments/{paymentKey}/cancel", paymentKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("cancelReason", reason))
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.error("토스 결제 취소 실패 paymentKey={}", paymentKey, e);
            return false;
        }
    }

    /**
     * 토스가 보낸 실패 이유를 보여 준다. 응답을 읽지 못하면 기본 문구를 쓴다.
     */
    private String rejectMessage(HttpClientErrorException e) {
        try {
            TossErrorResponse error = e.getResponseBodyAs(TossErrorResponse.class);
            if (error != null && error.message() != null) {
                return error.message();
            }
        } catch (RuntimeException ignored) {
            // 응답이 JSON이 아니면 기본 문구로 간다
        }
        return PaymentErrorCode.CONFIRM_REJECTED.getMessage();
    }
}