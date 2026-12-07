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


/** 인증 API: /api/auth/** (로그인 없이 누구나 호출 가능한 주소) */
@Tag(name = "Auth", description = "회원가입·로그인")
@RestController                  // 이 클래스의 메서드들은 JSON으로 응답한다
@RequestMapping("/api/auth")     // 이 클래스 주소들은 모두 /api/auth 로 시작
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @Operation(summary = "회원가입")
    @PostMapping("/signup")      // POST /api/auth/signup
    public ResponseEntity<SignupResponse> signup(@Valid @RequestBody SignupRequest request) {
        // @RequestBody: 요청 JSON → SignupRequest로 변환
        // @Valid: SignupRequest에 붙인 검사(@NotBlank 등) 실행
        SignupResponse response = authService.signup(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response); // 201 Created
    }

    @Operation(summary = "로그인", description = "성공하면 Access Token(30분)을 돌려준다.")
    @PostMapping("/login")       // POST /api/auth/login
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request); // 200 OK (ResponseEntity 없이 돌려주면 기본이 200)
    }
}