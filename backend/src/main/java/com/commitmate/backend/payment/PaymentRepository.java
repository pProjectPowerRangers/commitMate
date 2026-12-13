package com.commitmate.backend.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByOrderId(String orderId); // 승인 요청이 오면 orderId로 주문을 찾는다

    List<Payment> findByPayerIdAndStatusNotOrderByIdDesc(Long payerId, PaymentStatus status); // 내 결제 내역 (최신순)

    @Modifying(clearAutomatically = true)
    @Query("UPDATE Payment p SET p.status = :to WHERE p.orderId = :orderId AND p.status = :from")
    int changeStatus(@Param("orderId") String orderId,
                     @Param("from") PaymentStatus from,
                     @Param("to") PaymentStatus to);
}