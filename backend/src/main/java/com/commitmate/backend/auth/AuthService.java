package com.commitmate.backend.auth;

import com.commitmate.backend.auth.dto.LoginRequest;
import com.commitmate.backend.auth.dto.LoginResponse;
import com.commitmate.backend.auth.dto.SignupRequest;
import com.commitmate.backend.auth.dto.SignupResponse;
import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserErrorCode;
import com.commitmate.backend.user.UserException;
import com.commitmate.backend.user.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;

// 회원가입·로그인·토큰 재발급·로그아웃 로직
@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom(); // 예측 불가능한 난수 (보안용)

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtProvider jwtProvider;
    private final RefreshTokenRepository refreshTokenRepository;
    private final long refreshTokenDays;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtProvider jwtProvider,
                       RefreshTokenRepository refreshTokenRepository,
                       @Value("${jwt.refresh-token-expiration-days}") long refreshTokenDays) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtProvider = jwtProvider;
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshTokenDays = refreshTokenDays;
    }

    // 회원가입
    @Transactional
    public SignupResponse signup(SignupRequest request) {
        // 1) 이메일 정리: 앞뒤 공백 제거 + 소문자로 통일
        String email = request.email().strip().toLowerCase();

        // 2) 이미 가입된 이메일이면 409
        if (userRepository.existsByEmail(email)) {
            throw new UserException(UserErrorCode.DUPLICATE_EMAIL);
        }

        // 3) 비밀번호 암호화 → User 만들기
        String encodedPassword = passwordEncoder.encode(request.password());
        User user = new User(email, encodedPassword, request.name().strip());

        // 4) 저장
        // 같은 이메일로 "동시에" 가입하면 이메일 중복 검사를 둘 다 통과할 수 있다.
        // 그때는 DB 유니크 제약이 두 번째를 막는데, 그 에러(DataIntegrityViolationException)를
        // 500 대신 409로 바꿔 주려고 try-catch를 둔다.
        try {
            userRepository.saveAndFlush(user); // saveAndFlush = 저장을 "지금 바로" DB에 반영 → 에러도 여기서 바로 터짐
        } catch (DataIntegrityViolationException e) {
            throw new UserException(UserErrorCode.DUPLICATE_EMAIL);
        }

        return new SignupResponse(user.getId(), user.getEmail(), user.getName());
    }

    /**
     * 로그인: 이메일·비밀번호 확인 → Access Token + Refresh Token 발급
     * readOnly를 뺀 이유: 이제 Refresh Token을 DB에 저장(변경)하니까
     * READ_COMMITTED인 이유: MySQL 기본(REPEATABLE READ)은 없는 행을 FOR UPDATE로 찾으면 빈 자리(갭)를 잠근다.
     * 그러면 서로 다른 회원의 첫 로그인끼리 INSERT에서 막혀 데드락이 난다 (FirstLoginDeadlockTest).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public LoginResult login(LoginRequest request) {
        String email = request.email().strip().toLowerCase();

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new AuthException(AuthErrorCode.LOGIN_FAILED));

        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new AuthException(AuthErrorCode.LOGIN_FAILED);
        }

        String accessToken = jwtProvider.createAccessToken(user.getId());
        String refreshToken = issueRefreshToken(user);

        return new LoginResult(new LoginResponse(accessToken, user.getId(), user.getName()), refreshToken);
    }

    /**
     * 재발급: 쿠키의 재발급권으로 새 Access Token을 만들고, 재발급권도 새 값으로 바꾼다(rotation).
     * 같은 재발급권으로 두 요청이 동시에 와도 하나만 성공한다 (아래 rotateIfUnchanged).
     */
    @Transactional
    public LoginResult refresh(String refreshToken) {
        // 쿠키가 아예 없으면 null로 들어온다
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new AuthException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }

        // DB에 없으면 가짜이거나, 이미 교체·로그아웃된 옛 값
        RefreshToken saved = refreshTokenRepository.findByToken(refreshToken)
                .orElseThrow(() -> new AuthException(AuthErrorCode.INVALID_REFRESH_TOKEN));

        LocalDateTime now = LocalDateTime.now();
        if (saved.isExpired(now)) {
            throw new AuthException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }

        // ★ 변경 1: 회원 정보를 UPDATE 전에 미리 꺼내 둔다
        User user = saved.getUser();
        Long userId = user.getId();
        String name = user.getName();

        // ★ 변경 2: saved.rotate(...) 대신 "옛 값일 때만 바꾸기" UPDATE 한 줄
        // 두 요청이 동시에 와도 DB가 행을 잠가서 먼저 온 하나만 바꾸고(1),
        // 뒤의 요청은 이미 값이 바뀌어 있어서 바뀐 행이 0개가 된다 → 실패 처리
        String newRefreshToken = newRefreshTokenValue();
        int updated = refreshTokenRepository.rotateIfUnchanged(
                refreshToken, newRefreshToken, now.plusDays(refreshTokenDays));
        if (updated == 0) {
            throw new AuthException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }

        // ★ 변경 3: 교체에 성공한 뒤에 Access Token을 만든다
        String accessToken = jwtProvider.createAccessToken(userId);
        return new LoginResult(new LoginResponse(accessToken, userId, name), newRefreshToken);
    }

    // 로그아웃: DB에서 재발급권을 지운다. 쿠키가 없거나 이미 지워졌어도 에러 없이 끝낸다
    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByToken(refreshToken)
                .ifPresent(refreshTokenRepository::delete);
    }

    /**
     * 재발급권 만들기: 이 회원의 행이 있으면 값만 바꾸고, 없으면 새로 저장
     */
    private String issueRefreshToken(User user) {
        userRepository.findByIdForUpdate(user.getId());

        String token = newRefreshTokenValue();
        LocalDateTime expiresAt = LocalDateTime.now().plusDays(refreshTokenDays);

        Optional<RefreshToken> saved = refreshTokenRepository.findByUserIdForUpdate(user.getId());
        if (saved.isPresent()) {
            // 값만 바꾸면 save()를 안 불러도 트랜잭션이 끝날 때 JPA가 알아서 UPDATE 한다 (더티 체킹)
            saved.get().rotate(token, expiresAt);
        } else {
            refreshTokenRepository.save(new RefreshToken(user, token, expiresAt));
        }
        return token;
    }

    /**
     * 추측할 수 없는 랜덤 문자열 (32바이트 → 43글자, URL·쿠키에 안전한 문자만)
     */
    private String newRefreshTokenValue() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}