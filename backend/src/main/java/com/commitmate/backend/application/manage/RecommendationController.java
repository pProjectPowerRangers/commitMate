package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.manage.dto.RecommendedProjectsResponse;
import com.commitmate.backend.auth.AuthErrorCode;
import com.commitmate.backend.global.exception.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 홈 추천 API (C-11).
 *
 * <p>주의: SecurityConfig가 {@code GET /api/projects/{projectId}}를 공개로 열어 두어서 "/api/projects/recommended"도
 * 그 패턴에 걸려 토큰 없이 들어온다 (projectId 자리에 "recommended"). 그래서 여기서 직접 로그인 여부를 확인해 401 AUTH_001을 준다.
 * 주소 연결은 스프링이 글자 그대로인 "/recommended"를 {projectId}보다 먼저 골라서 ProjectController와 겹치지 않는다.
 */
@Tag(name = "Recommendation", description = "홈 나에게 맞는 프로젝트 (로그인 사용자)")
@RestController
@RequiredArgsConstructor
public class RecommendationController {

    private final RecommendationService recommendationService;

    @Operation(summary = "나에게 맞는 프로젝트",
            description = "모집 중 프로젝트 중 내가 합류하면 기여도가 높은 순 상위 5개 (기여도 → 매칭 점수 → 마감 빠른 순). "
                    + "내 프로젝트·이미 팀원인 프로젝트는 제외")
    @GetMapping("/api/projects/recommended")
    public RecommendedProjectsResponse recommended(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        if (userId == null) {
            throw new BusinessException(AuthErrorCode.UNAUTHORIZED);   // 공개 패턴에 걸려 토큰 없이 들어온 경우
        }
        return recommendationService.recommend(userId);
    }
}
