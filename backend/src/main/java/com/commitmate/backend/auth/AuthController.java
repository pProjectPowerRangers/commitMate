package com.commitmate.backend.auth;

import com.commitmate.backend.auth.dto.LoginRequest;
import com.commitmate.backend.auth.dto.LoginResponse;
import com.commitmate.backend.auth.dto.SignupRequest;
import com.commitmate.backend.auth.dto.SignupResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.CookieValue;

import java.time.Duration;


/**
 * 인증 API: /api/auth/** (로그인 없이 누구나 호출 가능한 주소)
 */
@Tag(name = "Auth", description = "회원가입·로그인")
@RestController                  // 이 클래스의 메서드들은 JSON으로 응답한다
@RequestMapping("/api/auth")     // 이 클래스 주소들은 모두 /api/auth 로 시작
public class AuthController {

    public static final String REFRESH_COOKIE = "refreshToken";

    private final AuthService authService;
    private final long refreshTokenDays;

    public AuthController(AuthService authService,
                          @Value("${jwt.refresh-token-expiration-days}") long refreshTokenDays) {
        this.authService = authService;
        this.refreshTokenDays = refreshTokenDays;
    }

    @Operation(summary = "회원가입")
    @PostMapping("/signup")      // POST /api/auth/signup
    public ResponseEntity<SignupResponse> signup(@Valid @RequestBody SignupRequest request) {
        // @RequestBody: 요청 JSON → SignupRequest로 변환
        // @Valid: SignupRequest에 붙인 검사(@NotBlank 등) 실행
        SignupResponse response = authService.signup(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response); // 201 Created
    }

    @Operation(summary = "로그인", description = "본문으로 Access Token(30분), httpOnly 쿠키로 Refresh Token(14일)을 준다.")
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        LoginResult result = authService.login(request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(result.refreshToken()).toString()) // 쿠키는 헤더로
                .body(result.response());                                                         // 토큰·회원 정보는 본문으로
    }

    /**
     * 재발급권 쿠키 만들기
     * - httpOnly: 자바스크립트로 못 읽음 → 해킹 스크립트(XSS)가 훔쳐 갈 수 없다
     * - secure: HTTPS에서만 전송 (크롬은 http://localhost도 예외로 허용)
     * - sameSite Lax: 다른 사이트에서 몰래 보내는 요청에는 안 붙는다
     * - path /api/auth: 재발급·로그아웃 주소에만 붙는다 (다른 API 요청엔 안 실려서 노출이 줄어듦)
     * - maxAge 14일: 브라우저가 14일 동안 보관
     */
    private ResponseCookie refreshCookie(String token) {
        return buildCookie(token, Duration.ofDays(refreshTokenDays));
    }

    private ResponseCookie expiredRefreshCookie() {
        return buildCookie("", Duration.ZERO);
    }

    private ResponseCookie buildCookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path("/api/auth")
                .maxAge(maxAge)
                .build();
    }

    @Operation(summary = "토큰 재발급",
            description = "refreshToken 쿠키로 새 Access Token을 준다. 쿠키도 새 값으로 바뀐다. 실패하면 401 AUTH_004 -> 로그인 화면으로.")
    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(
            // required = false: 쿠키가 없어도 400이 아니라 null로 받아서, 서비스가 AUTH_004로 처리하게
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        LoginResult result = authService.refresh(refreshToken);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(result.refreshToken()).toString())
                .body(result.response());
    }

    @Operation(summary = "로그아웃", description = "DB의 재발급권을 지우고 쿠키를 만료시킨다. 항상 204.")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        authService.logout(refreshToken);
        return ResponseEntity.noContent() // 204: 성공했고 돌려줄 본문은 없음
                .header(HttpHeaders.SET_COOKIE, expiredRefreshCookie().toString())
                .build();
    }
}