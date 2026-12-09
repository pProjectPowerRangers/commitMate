package com.commitmate.backend.user;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    boolean existsByEmail(String email);          // 가입할 때 이메일 중복 확인

    Optional<User> findByEmail(String email);// 로그인할 때 이메일로 찾기

    /**
     * 같은 회원으로 동시에 들어온 요청은 앞 요청의 트랜잭션이 끝날 때까지 여기서 기다린다.
     * 로그인할 때 재발급권 행이 두 번 만들어지는 걸 막는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);
}