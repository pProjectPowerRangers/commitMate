package com.commitmate.backend.ai.draft;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 공고 초안 API. 로그인한 회원만 쓴다 (SecurityConfig의 anyRequest().authenticated()). DB에는 아무것도 저장하지 않는다. */
@Tag(name = "AI Draft", description = "소개 글로 공고 초안 만들기")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/ai/project-draft")
public class ProjectDraftController {

    private final ProjectDraftService projectDraftService;

    public record Availability(boolean enabled) {}

    @Operation(summary = "공고 초안 기능이 켜져 있는지", description = "false면 등록 화면이 버튼을 숨긴다.")
    @GetMapping
    public Availability availability() {
        return new Availability(projectDraftService.enabled());
    }

    @Operation(summary = "공고 초안 만들기",
            description = "소개 글을 읽고 분야·모집 역할·요구 기술을 제안하고, 글에 적힌 마감일·활동 기간을 찾는다. 저장하지 않으며, 팀장이 고친 뒤 등록해야 공고가 된다.")
    @ApiResponse(responseCode = "200", description = "초안")
    @ApiResponse(responseCode = "400", description = "소개가 10자 미만이거나 2000자 초과")
    @ApiResponse(responseCode = "503", description = "꺼져 있거나 AI가 답하지 못함 (AI_001)")
    @PostMapping
    public ProjectDraftResponse draft(@Valid @RequestBody ProjectDraftRequest request) {
        return projectDraftService.draft(request.description());
    }
}
