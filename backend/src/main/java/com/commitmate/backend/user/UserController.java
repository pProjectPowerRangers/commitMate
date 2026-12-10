package com.commitmate.backend.user;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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

    @Operation(summary = "다른 사람 프로필", description = "회원 번호로 프로필 조회 (조회만 가능). 없으면 404 USER_003.")
    @GetMapping("/{userId}")
    public ProfileResponse profile(@PathVariable Long userId) {
        return userService.getProfile(userId);
    }
}