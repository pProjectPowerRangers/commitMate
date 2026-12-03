package com.commitmate.backend.project;

import com.commitmate.backend.common.PageResponse;
import com.commitmate.backend.project.dto.ProjectCreateRequest;
import com.commitmate.backend.project.dto.ProjectDetailResponse;
import com.commitmate.backend.project.dto.ProjectSearchCondition;
import com.commitmate.backend.project.dto.ProjectSummaryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageRequest;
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

    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 50;

    private final ProjectService projectService;

    // TODO(A-1 머지 후): @RequestHeader 대신 로그인한 사용자(@AuthenticationPrincipal)로 교체
    @Operation(summary = "프로젝트 등록", description = "프로젝트와 팀을 함께 만들고 작성자를 팀장으로 등록한다.")
    @ApiResponse(responseCode = "201", description = "등록 성공")
    @PostMapping
    public ResponseEntity<ProjectDetailResponse> create(
            @Parameter(description = "임시 로그인 사용자 ID") @RequestHeader(TEMP_USER_HEADER) Long userId,
            @Valid @RequestBody ProjectCreateRequest request) {
        Long projectId = projectService.create(userId, request);
        return ResponseEntity
                .created(URI.create("/api/projects/" + projectId))
                .body(projectService.getDetail(projectId));
    }

    /**
     * 정렬은 최신 등록순으로 고정이라 Pageable 대신 page·size만 받는다 (sort 파라미터가 Swagger에 보이면 헷갈려서).
     * 이상한 값은 400 대신 범위 안으로 맞춘다: page &lt; 0 → 0, size는 1~50.
     */
    @Operation(summary = "프로젝트 목록·검색",
            description = "키워드·분야·기술·모집 여부로 프로젝트를 찾는다. 조건은 모두 선택이고 같이 주면 AND, "
                    + "field·skillIds 안의 여러 값은 OR. 최신 등록순, page는 0부터.")
    @GetMapping
    public PageResponse<ProjectSummaryResponse> search(
            @ParameterObject ProjectSearchCondition condition,
            @Parameter(description = "페이지 번호 (0부터)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "페이지 크기 (최대 50)") @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int size) {
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE));
        return projectService.search(condition, pageable);
    }

    @Operation(summary = "프로젝트 단건 조회", description = "요구 기술, 역할별 모집 현황, 현재 팀 구성을 함께 반환한다.")
    @GetMapping("/{projectId}")
    public ProjectDetailResponse get(@PathVariable Long projectId) {
        return projectService.getDetail(projectId);
    }
}
