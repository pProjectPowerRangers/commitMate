package com.commitmate.backend.auth;

import com.commitmate.backend.user.User;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Refresh Token 저장소
 */
@Entity
@Table(name = "refresh_token")
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(nullable = false, unique = true, length = 100)
    private String token;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    protected RefreshToken() {}

    public RefreshToken(User user, String token, LocalDateTime expiresAt){
        this.user = user;
        this.token = token;
        this.expiresAt = expiresAt;
    }

    // 새 값으로 교체(다시 로그인하거나 재발급할 때)
    public void rotate(String newToken, LocalDateTime newExpiresAt){
        this.token = newToken;
        this.expiresAt = newExpiresAt;
    }

    public boolean isExpired(LocalDateTime now) {
        return !expiresAt.isAfter(now);
    }

    public User getUser(){
        return user;
    }

    public String getToken(){
        return token;
    }

    public LocalDateTime getExpiresAt(){
        return expiresAt;
    }
}
