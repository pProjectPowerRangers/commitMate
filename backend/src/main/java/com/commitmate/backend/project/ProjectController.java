package com.commitmate.backend.project;

import com.commitmate.backend.project.dto.ProjectCreateRequest;
import com.commitmate.backend.project.dto.ProjectDetailResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@Tag(name = "Project", description = "프로젝트 모집글")
@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
public class ProjectController {

    /** 인증 붙기 전 임시 사용자 ID 헤더 (주차별 계획 1주차). 팀 전체가 같은 이름을 쓴다 */
    public static final String TEMP_USER_HEADER = "X-User-Id";

    private final ProjectService projectService;

    // TODO(A-1 머지 후): @RequestHeader 대신 로그인한 사용자(@AuthenticationPrincipal)로 교체
    @Operation(summary = "프로젝트 등록", description = "프로젝트와 팀을 함께 만들고 작성자를 팀장으로 등록한다.")
    @PostMapping
    public ResponseEntity<ProjectDetailResponse> create(
            @Parameter(description = "임시 로그인 사용자 ID") @RequestHeader(TEMP_USER_HEADER) Long userId,
            @Valid @RequestBody ProjectCreateRequest request) {
        Long projectId = projectService.create(userId, request);
        return ResponseEntity
                .created(URI.create("/api/projects/" + projectId))
                .body(projectService.getDetail(projectId));
    }

    @Operation(summary = "프로젝트 단건 조회", description = "요구 기술, 역할별 모집 현황, 현재 팀 구성을 함께 반환한다.")
    @GetMapping("/{projectId}")
    public ProjectDetailResponse get(@PathVariable Long projectId) {
        return projectService.getDetail(projectId);
    }
}
