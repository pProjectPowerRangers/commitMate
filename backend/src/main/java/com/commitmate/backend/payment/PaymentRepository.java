package com.commitmate.backend.payment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByOrderId(String orderId); // 승인 요청이 오면 orderId로 주문을 찾는다
}