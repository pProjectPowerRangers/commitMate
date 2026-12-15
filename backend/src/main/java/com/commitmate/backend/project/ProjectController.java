package com.commitmate.backend.project;

import com.commitmate.backend.common.PageResponse;
import com.commitmate.backend.project.dto.ProjectCreateRequest;
import com.commitmate.backend.project.dto.ProjectDetailResponse;
import com.commitmate.backend.project.dto.ProjectSearchCondition;
import com.commitmate.backend.project.dto.ProjectStatusRequest;
import com.commitmate.backend.project.dto.ProjectStatusResponse;
import com.commitmate.backend.project.dto.ProjectSummaryResponse;
import com.commitmate.backend.project.dto.ProjectUpdateRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@Tag(name = "Project", description = "프로젝트 모집글")
@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
public class ProjectController {

    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 50;

    private final ProjectService projectService;
    private final ProjectManageService projectManageService;

    /**
     * 작성자(팀장)는 토큰 속 회원 번호로만 정한다 (B-12).
     * 예전 X-User-Id 헤더는 아무 번호나 적을 수 있어서 남의 이름으로 등록할 수 있었다 → 헤더를 아예 안 읽는다.
     */
    @Operation(summary = "프로젝트 등록", description = "프로젝트와 팀을 함께 만들고 로그인한 회원을 팀장으로 등록한다.")
    @ApiResponse(responseCode = "201", description = "등록 성공")
    @ApiResponse(responseCode = "401", description = "토큰 없음·잘못됨 (AUTH_001)")
    @PostMapping
    public ResponseEntity<ProjectDetailResponse> create(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,   // 로그인한 회원 번호 (토큰에서 꺼냄)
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

    @Operation(summary = "프로젝트 수정 (팀장)",
            description = "모집글 전체를 이 내용으로 바꾼다. 모집 중일 때만 가능. "
                    + "역할은 정원을 충원 수 아래로 줄일 수 없고, 충원된 사람이나 지원서가 있는 역할은 지울 수 없다. "
                    + "정원을 줄여 모든 역할이 차면 바로 마감된다. 팀장 역할(leaderRole)은 바꾸지 않는다.")
    @ApiResponse(responseCode = "200", description = "수정 성공 (수정된 상세)")
    @ApiResponse(responseCode = "400", description = "입력 값 오류, 분야 개수·날짜 순서(PROJECT_002~004), 역할·기술 중복(PROJECT_005·006), 필수 기술 없음(PROJECT_010)")
    @ApiResponse(responseCode = "403", description = "팀장 아님 (PROJECT_012)")
    @ApiResponse(responseCode = "404", description = "프로젝트 없음 (PROJECT_001)")
    @ApiResponse(responseCode = "409", description = "모집 중 아님 (PROJECT_011), 정원 < 충원 수 (PROJECT_015), 사용 중인 역할 삭제 (PROJECT_016)")
    @PutMapping("/{projectId}")
    public ProjectDetailResponse update(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,   // 로그인한 회원 번호 (토큰에서 꺼냄)
            @PathVariable Long projectId,
            @Valid @RequestBody ProjectUpdateRequest request) {
        return projectManageService.update(userId, projectId, request);
    }

    @Operation(summary = "프로젝트 삭제 (팀장)", description = "팀장 말고 팀원이 없을 때만 삭제된다. 지원서와 팀도 함께 지워진다.")
    @ApiResponse(responseCode = "204", description = "삭제 성공")
    @ApiResponse(responseCode = "403", description = "팀장 아님 (PROJECT_012)")
    @ApiResponse(responseCode = "404", description = "프로젝트 없음 (PROJECT_001)")
    @ApiResponse(responseCode = "409", description = "팀원이 있음 (PROJECT_013)")
    @DeleteMapping("/{projectId}")
    public ResponseEntity<Void> delete(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,   // 로그인한 회원 번호 (토큰에서 꺼냄)
            @PathVariable Long projectId) {
        projectManageService.delete(userId, projectId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "프로젝트 상태 변경 (팀장)",
            description = "CLOSED(마감, 모집 중일 때) · IN_PROGRESS(시작, 마감일 때) · COMPLETED(완료, 진행 중일 때). "
                    + "마감하면 검토 중 지원서는 모두 거절되고 그 수를 autoRejectedCount로 준다. "
                    + "마감일이 지난 모집은 매일 자정 자동으로 마감된다.")
    @ApiResponse(responseCode = "200", description = "변경 성공")
    @ApiResponse(responseCode = "403", description = "팀장 아님 (PROJECT_012)")
    @ApiResponse(responseCode = "404", description = "프로젝트 없음 (PROJECT_001)")
    @ApiResponse(responseCode = "409", description = "마감하려는데 모집 중 아님 (PROJECT_011), 순서가 안 맞음 (PROJECT_014)")
    @PatchMapping("/{projectId}/status")
    public ProjectStatusResponse changeStatus(
            @Parameter(hidden = true) @AuthenticationPrincipal Long userId,   // 로그인한 회원 번호 (토큰에서 꺼냄)
            @PathVariable Long projectId,
            @Valid @RequestBody ProjectStatusRequest request) {
        return projectManageService.changeStatus(userId, projectId, request.status());
    }
}
