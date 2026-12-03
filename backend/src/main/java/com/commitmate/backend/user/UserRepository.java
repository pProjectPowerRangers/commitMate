package com.commitmate.backend.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    boolean existsByEmail(String email);          // 가입할 때 이메일 중복 확인
    Optional<User> findByEmail(String email);     // 로그인할 때 이메일로 찾기
}