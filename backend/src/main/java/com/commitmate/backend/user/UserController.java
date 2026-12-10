package com.commitmate.backend.user;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "User", description = "프로필 조회·수정")
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @Operation(summary = "내 프로필", description = "로그인한 사용자의 프로필. profileComplete가 false면 프로필 편집이 필요하다.")
    @GetMapping("/me/profile")
    public ProfileResponse myProfile(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return userService.getProfile(userId);
    }


    @Operation(summary = "내 프로필 수정", description = "편집 화면 값을 통째로 보낸다. 주당 시간 1~40·시간대 1개 이상 필수, 기술 레벨 1~4, 같은 기술 중복 불가. 다른 사람 프로필은 고칠 수 없다(주소에 번호가 없음).")
    @PutMapping("/me/profile")
    public ProfileResponse updateMyProfile(@Parameter(hidden = true) @AuthenticationPrincipal Long userId,
                                           @Valid @RequestBody ProfileUpdateRequest request) {
        return userService.updateProfile(userId, request);
    }

    @Operation(summary = "다른 사람 프로필", description = "회원 번호로 프로필 조회 (조회만 가능). 없으면 404 USER_003.")
    @GetMapping("/{userId}")
    public ProfileResponse profile(@PathVariable Long userId) {
        return userService.getProfile(userId);
    }
}