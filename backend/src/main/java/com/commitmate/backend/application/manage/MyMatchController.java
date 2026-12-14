package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.manage.dto.MyMatchResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 내 매칭 미리보기 API (C-9). 로그인 필수: SecurityConfig가 GET /api/projects/{projectId} 한 단계만 공개라서
 * /api/projects/{projectId}/my-match는 토큰이 없으면 401 AUTH_001.
 *
 * <p>ApplicantController와 같은 이유로 application 패키지 안에 둔다 (예외 처리 범위).
 */
@Tag(name = "MyMatch", description = "내 매칭 미리보기 (로그인 사용자)")
@RestController
@RequiredArgsConstructor
public class MyMatchController {

    private final MyMatchService myMatchService;

    @Operation(summary = "내 매칭 미리보기",
            description = "지금 지원한다면의 매칭 점수·부분 점수·기여도·커버리지 전/후·기술별 비교·추천 이유. "
                    + "viewer = CANDIDATE·MEMBER·LEADER, 팀원·팀장은 기여도·커버리지가 null")
    @GetMapping("/api/projects/{projectId}/my-match")
    public MyMatchResponse myMatch(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
            @PathVariable Long projectId) {
        return myMatchService.myMatch(userId, projectId);
    }
}
