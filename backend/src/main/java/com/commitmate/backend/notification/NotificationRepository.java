package com.commitmate.backend.notification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** 내 알림 최근 50개 (id가 클수록 최근) */
    List<Notification> findTop50ByRecipientIdOrderByIdDesc(Long recipientId);

    long countByRecipientIdAndReadFalse(Long recipientId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Notification n set n.read = true where n.recipientId = :recipientId and n.read = false")
    void markAllRead(@Param("recipientId") Long recipientId);
}
