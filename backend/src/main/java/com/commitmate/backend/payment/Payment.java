package com.commitmate.backend.payment;

import com.commitmate.backend.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "payments")
@Getter
public class Payment extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String orderId;

    @Column(nullable = false)
    private Long projectId;

    @Column(nullable = false)
    private Long payerId;

    @Column(nullable = false)
    private int amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(length = 200) // 토스가 승인할 때 주는 결제 번호. 승인 전에는 비어 있다
    private String paymentKey;

    private LocalDateTime approvedAt;

    protected Payment() {
    }

    public Payment(Long projectId, Long payerId, int amount) {
        this.orderId = UUID.randomUUID().toString();
        this.projectId = projectId;
        this.payerId = payerId;
        this.amount = amount;
        this.status = PaymentStatus.READY;
    }

    public void complete(String paymentKey, LocalDateTime approvedAt) {
        if (status != PaymentStatus.IN_PROGRESS) {
            throw new IllegalStateException("IN_PROGRESS가 아닌 주문은 완료할 수 없습니다: " + orderId);
        }
        this.status = PaymentStatus.DONE;
        this.paymentKey = paymentKey;
        this.approvedAt = approvedAt;
    }
}
