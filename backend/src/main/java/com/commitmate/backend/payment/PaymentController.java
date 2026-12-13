package com.commitmate.backend.payment;

import com.commitmate.backend.payment.dto.*;
import com.commitmate.backend.payment.dto.PaymentHistoryResponse;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;


import java.util.List;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;
    private final PaymentConfirmService paymentConfirmService;

    public PaymentController(PaymentService paymentService, PaymentConfirmService paymentConfirmService) {
        this.paymentService = paymentService;
        this.paymentConfirmService = paymentConfirmService;
    }

    /**
     * 상단 노출 주문 만들기. 응답 값으로 프론트가 토스 결제창을 연다.
     */
    @PostMapping("/orders")
    public ResponseEntity<PaymentOrderResponse> createOrder(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
            @Valid @RequestBody PaymentOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(paymentService.createOrder(userId, request.projectId()));
    }

    @PostMapping("/confirm")
    public PaymentConfirmResponse confirm(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
            @Valid @RequestBody PaymentConfirmRequest request) {
        return paymentConfirmService.confirm(userId, request);
    }

    @PostMapping("/fail")
    public ResponseEntity<Void> fail(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
            @Valid @RequestBody PaymentFailRequest request) {
        paymentService.recordFail(userId, request.orderId(), request.code());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public List<PaymentHistoryResponse> myPayments(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return paymentService.getMyPayments(userId);
    }

}