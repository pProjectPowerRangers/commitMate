package com.commitmate.backend.project.review;

import com.commitmate.backend.project.review.dto.KeywordOptionsResponse;
import com.commitmate.backend.project.review.dto.ReviewCreateRequest;
import com.commitmate.backend.project.review.dto.ReviewRequestResponse;
import com.commitmate.backend.project.review.dto.ReviewResponse;
import com.commitmate.backend.project.review.dto.ReviewTargetsResponse;
import com.commitmate.backend.project.review.dto.TemperatureResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 협업 온도·팀원 평가 API (B-8). 모두 로그인 필요 (SecurityConfig의 anyRequest().authenticated()).
 */
@Tag(name = "Review", description = "협업 온도·팀원 평가")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;
    private final CollabTemperatureService temperatureService;

    @Operation(summary = "팀원 평가하기",
            description = "완료된 프로젝트의 팀원을 키워드로 평가한다. 완료 후 14일 안, 팀에서 7일 이상 함께한 팀원만. "
                    + "칭찬·아쉬움 각각 0~3개(합쳐서 1개 이상). 칭찬 1개 +0.1℃, 아쉬움 1개 −0.2℃. 제출 후 수정·삭제 불가.")
    @ApiResponse(responseCode = "201", description = "평가 저장, 상대 온도 반영")
    @ApiResponse(responseCode = "400", description = "자기 자신(REVIEW_004), 키워드 0개(REVIEW_005), 3개 초과(REVIEW_006), 상대가 팀원 아님(REVIEW_007)")
    @ApiResponse(responseCode = "403", description = "내가 이 프로젝트 팀원이 아님 (REVIEW_003)")
    @ApiResponse(responseCode = "404", description = "프로젝트 없음 (PROJECT_001)")
    @ApiResponse(responseCode = "409", description = "평가 기간 아님(REVIEW_001), 이미 평가함(REVIEW_002), 함께한 기간 7일 미만(REVIEW_008)")
    @PostMapping("/projects/{projectId}/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewResponse write(@Parameter(hidden = true) @AuthenticationPrincipal Long userId,
                                @PathVariable Long projectId,
                                @Valid @RequestBody ReviewCreateRequest request) {
        return reviewService.write(userId, projectId, request);
    }

    @Operation(summary = "평가할 팀원 목록 (평가하기 화면)",
            description = "나를 뺀 팀원과 상태: REVIEWABLE·REVIEWED·TOO_SHORT(함께한 기간 7일 미만)·CLOSED(평가 기간 아님).")
    @ApiResponse(responseCode = "403", description = "이 프로젝트 팀원이 아님 (REVIEW_003)")
    @ApiResponse(responseCode = "404", description = "프로젝트 없음 (PROJECT_001)")
    @GetMapping("/projects/{projectId}/reviews/targets")
    public ReviewTargetsResponse targets(@Parameter(hidden = true) @AuthenticationPrincipal Long userId,
                                         @PathVariable Long projectId) {
        return reviewService.targets(userId, projectId);
    }

    @Operation(summary = "마이페이지 평가할 팀원",
            description = "평가 기간 안이고 아직 평가할 팀원이 남은 완료 프로젝트. 마감이 가까운 순서.")
    @GetMapping("/users/me/review-requests")
    public List<ReviewRequestResponse> requests(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return reviewService.requests(userId);
    }

    @Operation(summary = "협업 온도 (프로필)",
            description = "온도, 받은 평가 수, 완료한 프로젝트 수, 받은 칭찬 상위 3개. "
                    + "평가 3건 미만이면 fewReviews = true. 아쉬움 횟수(regrets)는 본인 프로필일 때만 내려 준다.")
    @ApiResponse(responseCode = "404", description = "회원 없음 (USER_003)")
    @GetMapping("/users/{userId}/temperature")
    public TemperatureResponse temperature(@Parameter(hidden = true) @AuthenticationPrincipal Long viewerId,
                                           @PathVariable Long userId) {
        return temperatureService.get(viewerId, userId);
    }

    @Operation(summary = "평가 키워드 목록", description = "평가 화면에 띄울 칭찬·아쉬움 키워드와 문구.")
    @GetMapping("/reviews/keywords")
    public KeywordOptionsResponse keywords() {
        return KeywordOptionsResponse.of(ReviewRules.MAX_PRAISES);
    }
}
