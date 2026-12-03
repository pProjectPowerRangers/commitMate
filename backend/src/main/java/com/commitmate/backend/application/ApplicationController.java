package com.commitmate.backend.application;

import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.application.dto.ApplicationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

import static com.commitmate.backend.project.ProjectController.TEMP_USER_HEADER;

@Tag(name = "Application", description = "프로젝트 지원")
@RestController // "이 클래스는 HTTP 요청을 받고, 돌려주는 값을 JSON으로 바꿔서 응답한다"는 뜻
@RequiredArgsConstructor
public class ApplicationController {

    private final ApplicationService applicationService;

    // TODO(A-1 머지 후): @RequestHeader 대신 로그인한 사용자(@AuthenticationPrincipal)로 교체
    @Operation(summary = "프로젝트 지원",
            description = "역할과 동기를 적어 지원한다. 취소했던 프로젝트면 같은 지원서를 다시 검토 중으로 되돌린다.")
    @PostMapping("/api/projects/{projectId}/applications")
    public ResponseEntity<ApplicationResponse> apply(
            @Parameter(description = "임시 로그인 사용자 ID") @RequestHeader(TEMP_USER_HEADER) Long userId,
            @PathVariable Long projectId,
            @Valid @RequestBody ApplicationCreateRequest request) {
        ApplicationResponse response = applicationService.apply(userId, projectId, request);
        return ResponseEntity
                .created(URI.create("/api/applications/" + response.applicationId()))
                .body(response);
    }

    @Operation(summary = "지원 취소", description = "검토 중인 내 지원서만 취소할 수 있다. 행은 지우지 않고 상태만 CANCELED로 바꾼다.")
    @DeleteMapping("/api/applications/{applicationId}")
    public ResponseEntity<Void> cancel(
            @Parameter(description = "임시 로그인 사용자 ID") @RequestHeader(TEMP_USER_HEADER) Long userId,
            @PathVariable Long applicationId) {
        applicationService.cancel(userId, applicationId);
        return ResponseEntity.noContent().build(); // 204: 성공, 돌려줄 본문 없음
    }
}
