package com.commitmate.backend.auth;

import com.commitmate.backend.auth.dto.SignupRequest;
import com.commitmate.backend.auth.dto.SignupResponse;
import com.commitmate.backend.auth.jwt.JwtProvider;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserErrorCode;
import com.commitmate.backend.user.UserException;
import com.commitmate.backend.user.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.commitmate.backend.auth.dto.LoginRequest;
import com.commitmate.backend.auth.dto.LoginResponse;
import com.commitmate.backend.auth.jwt.JwtProvider;

// 회원가입·로그인 로직 (로그인은 다음 PR에서 추가)
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtProvider jwtProvider;

    // 생성자 주입: 스프링이 보관 중인 UserRepository, PasswordEncoder를 넣어 준다
    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtProvider jwtProvider) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtProvider = jwtProvider;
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
        //    같은 이메일로 "동시에" 가입하면 이메일 중복 검사를 둘 다 통과할 수 있다.
        //    그때는 DB 유니크 제약이 두 번째를 막는데, 그 에러(DataIntegrityViolationException)를
        //    500 대신 409로 바꿔 주려고 try-catch를 둔다.
        try {
            userRepository.saveAndFlush(user); // saveAndFlush = 저장을 "지금 바로" DB에 반영 → 에러도 여기서 바로 터짐
        } catch (DataIntegrityViolationException e) {
            throw new UserException(UserErrorCode.DUPLICATE_EMAIL);
        }

        return new SignupResponse(user.getId(), user.getEmail(), user.getName());
    }

    /**
     * 로그인: 이메일·비밀번호 확인 → Access Token 발급
     * readOnly = true: 조회만 하는 작업이라고 알려줌 (DB를 바꾸지 않음)
     */
    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        // 1) 가입할 때와 똑같이 정리해서 찾는다 (A@b.com → a@b.com)
        String email = request.email().strip().toLowerCase();

        // 2) 이메일로 회원 찾기. 없으면 401 (메시지는 비밀번호 틀릴 때와 같게)
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new AuthException(AuthErrorCode.LOGIN_FAILED));

        // 3) 비밀번호 확인: 입력한 원래 비밀번호 vs DB의 암호화된 값
        //    (equals로 비교하면 안 됨! BCrypt는 matches로만 비교할 수 있다)
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new AuthException(AuthErrorCode.LOGIN_FAILED);
        }

        // 4) 출입증 발급
        String accessToken = jwtProvider.createAccessToken(user.getId());
        return new LoginResponse(accessToken, user.getId(), user.getName());
    }
}