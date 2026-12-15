package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.manage.dto.AiReasonResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 지원자 상세의 AI 설명 (F5). 상세 API와 따로 둔 이유:
 * AI는 몇 초 걸릴 수 있어서, 상세(점수·막대)는 먼저 보여 주고 AI 문장은 뒤따라 채우려고.
 *
 * <p>ApplicantController에 메서드를 더하지 않고 새 컨트롤러로 만든 이유:
 * 기존 @WebMvcTest(ApplicantControllerTest·ApplicationAuthTest)가 새 의존성 때문에 깨지지 않게.
 */
@Tag(name = "Applicant", description = "지원자 목록·상세, 팀 밸런스 (팀장 전용)")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/projects/{projectId}")
public class AiReasonController {

    private final AiReasonService aiReasonService;

    @Operation(summary = "지원자 AI 설명 (팀장)",
            description = "계산 근거로 만든 두 문장. AI가 꺼져 있거나 실패하면 text = null (화면은 규칙 기반 추천 이유만 표시)")
    @GetMapping("/applicants/{applicationId}/ai-reason")
    public AiReasonResponse aiReason(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
            @PathVariable Long projectId,
            @PathVariable Long applicationId) {
        return aiReasonService.aiReason(userId, projectId, applicationId);
    }
}
