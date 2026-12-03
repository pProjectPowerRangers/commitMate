package com.commitmate.backend.auth;

import com.commitmate.backend.auth.dto.SignupRequest;
import com.commitmate.backend.auth.dto.SignupResponse;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserErrorCode;
import com.commitmate.backend.user.UserException;
import com.commitmate.backend.user.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 회원가입·로그인 로직 (로그인은 다음 PR에서 추가)
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    // 생성자 주입: 스프링이 보관 중인 UserRepository, PasswordEncoder를 넣어 준다
    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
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
}