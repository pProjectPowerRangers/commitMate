package com.commitmate.backend.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByOrderId(String orderId); // 승인 요청이 오면 orderId로 주문을 찾는다

    @Modifying(clearAutomatically = true)
    @Query("UPDATE Payment p SET p.status = :to WHERE p.orderId = :orderId AND p.status = :from")
    int changeStatus(@Param("orderId") String orderId,
                     @Param("from") PaymentStatus from,
                     @Param("to") PaymentStatus to);
}