package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.manage.dto.ApplicantDetailResponse;
import com.commitmate.backend.application.manage.dto.ApplicantListResponse;
import com.commitmate.backend.application.manage.dto.BalanceResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * 프로젝트 관리 화면(지원자 탭·밸런스 탭) API (C-4). 전부 팀장 전용 조회.
 *
 * <p>ApplyException(APPLY_014 등)은 공통 BusinessException이라 GlobalExceptionHandler가 400·403·404로 바꿔 준다.
 * 단, application 패키지 아래에 그대로 둬야 한다: 낙관적 락 충돌(@Version) 409 APPLY_009는 아직
 * ApplicationExceptionHandler(basePackageClasses = ApplicationController)가 처리해서, 패키지 밖으로 옮기면 500이 된다 (#86 현서 리뷰).
 *
 * <p>userId는 로그인 토큰에서 나온다(@AuthenticationPrincipal, 자세한 설명은 ApplicationController).
 * 예전 X-User-Id 헤더는 아무 번호나 넣을 수 있어서 남의 번호로 팀장 행세가 가능했다 → 헤더를 아예 안 읽는다.
 * {@code @Parameter(hidden = true)}: Swagger 화면에 userId 입력칸이 안 생기게 (토큰은 Authorization: Bearer 헤더로)
 */
@Tag(name = "Applicant", description = "지원자 목록·상세, 팀 밸런스 (팀장 전용)")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/projects/{projectId}")
public class ApplicantController {

    private final ApplicantQueryService applicantQueryService;
    private final BalanceService balanceService;

    @Operation(summary = "지원자 목록 (팀장)",
            description = "sort = contribution(기본)·match·date, status = PENDING(기본)·APPROVED·REJECTED. 서버가 정렬해서 내려준다.")
    @GetMapping("/applicants")
    public ApplicantListResponse list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
            @PathVariable Long projectId,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String status) {
        return applicantQueryService.list(userId, projectId, sort, status);
    }

    @Operation(summary = "지원자 상세 (팀장)", description = "점수 내역, 커버리지 전/후, 기술별 3색 막대, 추천 이유 문장")
    @GetMapping("/applicants/{applicationId}")
    public ApplicantDetailResponse detail(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
            @PathVariable Long projectId,
            @PathVariable Long applicationId) {
        return applicantQueryService.detail(userId, projectId, applicationId);
    }

    @Operation(summary = "팀 밸런스 (팀장)", description = "기술별 커버리지(필수 먼저), 역할별 충원, 커버리지 점수, 부족 제안 최대 3개")
    @GetMapping("/balance")
    public BalanceResponse balance(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
            @PathVariable Long projectId) {
        return balanceService.balance(userId, projectId);
    }
}
