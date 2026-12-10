package com.commitmate.backend.user;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * 프로필 조회 (내 것이든 남의 것이든 같은 메서드). 없는 번호면 404 USER_003.
     */
    @Transactional(readOnly = true)
    public ProfileResponse getProfile(Long userId) {
        User user = userRepository.findWithSkillsById(userId)
                .orElseThrow(() -> new UserException(UserErrorCode.USER_NOT_FOUND)); // 없으면 404
        return ProfileResponse.from(user); // 응답 모양으로 바꿔서 돌려준다
    }
}