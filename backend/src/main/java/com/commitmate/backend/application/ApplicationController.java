package com.commitmate.backend.application;

import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.application.dto.ApplicationDecisionResponse;
import com.commitmate.backend.application.dto.ApplicationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

// userId = JwtAuthenticationFilter가 토큰에서 꺼내 SecurityContext에 넣은 회원 번호(Long) (#68).
// 예전 X-User-Id 헤더는 아무 번호나 넣을 수 있어서 남의 토큰으로 팀장 행세가 가능했다 → 헤더를 아예 안 읽는다.
// @Parameter(hidden = true): Swagger 화면에 userId 입력칸이 안 생기게 (토큰은 Authorization: Bearer 헤더로)
/*
 * [로그인 사용자 받는 법] userId는 요청 헤더가 아니라 로그인 토큰에서 나온다.
 *  1) JwtAuthenticationFilter(#68)가 Authorization: Bearer 토큰을 검사하고 회원 번호(Long)를 꺼내 SecurityContext에 넣는다.
 *  2) @AuthenticationPrincipal Long userId 가 그 번호를 꺼내 준다.
 *  - 토큰이 없거나 가짜면 SecurityConfig가 컨트롤러 전에 401(AUTH_001)로 막는다 → 여기서 userId는 null이 아니다.
 *  - 예전 X-User-Id 헤더는 누구나 아무 번호나 적을 수 있어서(2번 회원이 X-User-Id: 1을 넣으면 팀장 검사 통과) 이제 읽지 않는다.
 *  - Swagger에서 테스트할 땐 오른쪽 위 Authorize에 로그인으로 받은 토큰을 넣는다. (@Parameter(hidden = true)라 userId 입력칸은 안 보임)
 */

@Tag(name = "Application", description = "프로젝트 지원")
@RestController // "이 클래스는 HTTP 요청을 받고, 돌려주는 값을 JSON으로 바꿔서 응답한다"는 뜻
@RequiredArgsConstructor
public class ApplicationController {

    private final ApplicationService applicationService;

    @Operation(summary = "프로젝트 지원",
            description = "역할과 동기를 적어 지원한다. 취소했던 프로젝트면 같은 지원서를 다시 검토 중으로 되돌린다.")
    @PostMapping("/api/projects/{projectId}/applications")
    public ResponseEntity<ApplicationResponse> apply(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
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
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
            @PathVariable Long applicationId) {
        applicationService.cancel(userId, applicationId);
        return ResponseEntity.noContent().build(); // 204: 성공, 돌려줄 본문 없음
    }

    // C-3. 상태만 바꾸는 게 아니라 팀원 추가·마감까지 하는 "동작"이라 POST + 동사 경로 (/approve, /reject)
    @Operation(summary = "지원 승인 (팀장)",
            description = "검토 중인 지원서를 승인해 팀원으로 넣는다. 모든 역할 정원이 차면 모집이 마감되고 남은 검토 중 지원서는 자동 거절된다.")
    @PostMapping("/api/applications/{applicationId}/approve")
    public ResponseEntity<ApplicationDecisionResponse> approve(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
            @PathVariable Long applicationId) {
        return ResponseEntity.ok(applicationService.approve(userId, applicationId));   // 200 + 바뀐 상태
    }
    // reject도 같은 모양, 경로만 /reject

    @Operation(summary = "지원 거절 (팀장)", description = "검토 중인 지원서를 거절한다. 거절된 사람은 이 프로젝트에 다시 지원할 수 없다.")
    @PostMapping("/api/applications/{applicationId}/reject")
    public ResponseEntity<ApplicationDecisionResponse> reject(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,
            @PathVariable Long applicationId) {
        return ResponseEntity.ok(applicationService.reject(userId, applicationId));
    }
}
