package com.commitmate.backend.auth;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
    Optional<RefreshToken> findByToken(String token);

    Optional<RefreshToken> findByUser_Id(Long userId);

    /**
     * 토큰이 아직 옛 값일 때만 새 값으로 바꾼다.
     * 찾기와 바꾸기를 SQL 한 줄로 합쳐서, 동시에 두 요청이 와도 DB가 행을 잠가 한 번만 성공한다!
     */
    @Modifying // SELECT가 아니라 UPDATE라고 알려 준다
    @Query("UPDATE RefreshToken r SET r.token = :newToken, r.expiresAt = :expiresAt WHERE r.token = :oldToken")
    int rotateIfUnchanged(@Param("oldToken") String oldToken,
                          @Param("newToken") String newToken,
                          @Param("expiresAt") LocalDateTime expiresAt);

    /**
     * 회원의 재발급권을 "잠금 조회"로 찾는다 (SELECT ... FOR UPDATE)
     * 잠금 조회는 트랜잭션의 옛날 사진(스냅샷)이 아니라 지금 DB의 최신 값을 읽는다.
     * → 앞 요청이 방금 만든 행도 보인다. 로그인할 때만 쓴다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RefreshToken r WHERE r.user.id = :userId")
    Optional<RefreshToken> findByUserIdForUpdate(@Param("userId") Long userId);
}
