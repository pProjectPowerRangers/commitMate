package com.commitmate.backend.application.manage.assistant;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 팀장 AI 도우미 API. 읽기만 하고 DB에 아무것도 저장하지 않는다. */
@Tag(name = "AI Assistant", description = "팀장이 지원자에 대해 질문하기")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/projects/{projectId}/assistant")
public class TeamAssistantController {

    private final TeamAssistantService teamAssistantService;

    public record Availability(boolean enabled) {}

    @Operation(summary = "도우미가 켜져 있는지", description = "false면 화면이 질문 칸을 숨긴다.")
    @GetMapping
    public Availability availability() {
        return new Availability(teamAssistantService.enabled());
    }

    @Operation(summary = "도우미에게 질문하기 (팀장)", description = "AI가 팀 밸런스·지원자 조회를 골라 부르고 그 결과로 답한다. 몇 초 걸린다.")
    @ApiResponse(responseCode = "200", description = "답과 근거")
    @ApiResponse(responseCode = "400", description = "질문이 2자 미만이거나 200자 초과")
    @ApiResponse(responseCode = "403", description = "팀장이 아님 (APPLY_014)")
    @ApiResponse(responseCode = "503", description = "꺼져 있거나 AI가 답하지 못함 (AI_002)")
    @PostMapping
    public AssistantAnswer ask(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
            @PathVariable Long projectId,
            @Valid @RequestBody AssistantQuestion request) {
        return teamAssistantService.ask(userId, projectId, request.question());
    }
}
