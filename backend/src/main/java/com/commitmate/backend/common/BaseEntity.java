package com.commitmate.backend.common;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

/**
 * 모든 엔티티가 상속하는 공통 부모. 생성 시각(createdAt)을 자동으로 채운다.
 *
 * <p>동작하려면 {@link JpaAuditingConfig}의 @EnableJpaAuditing이 필요하다.
 * 나중에 수정 시각이 필요해지면 여기에 @LastModifiedDate updatedAt 한 줄만 추가하면 된다.
 */
@Getter
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseEntity {

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
