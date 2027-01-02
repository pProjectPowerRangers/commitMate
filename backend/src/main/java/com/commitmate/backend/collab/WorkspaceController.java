package com.commitmate.backend.collab;

import com.commitmate.backend.collab.dto.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 협업 공간 (D). 로그인 필요, 팀원(팀장 포함)만. 사용자는 토큰으로 정해진다.
 * 명세: docs/api/workspace.md
 */
@Tag(name = "Workspace", description = "협업 공간")
@RestController
@RequestMapping("/api/workspaces")
@RequiredArgsConstructor
public class WorkspaceController {

    private final WorkspaceService workspaceService;
    private final TeamMeetingService meetingService;
    private final LinkCategoryService linkCategoryService;

    @Operation(summary = "내 협업 공간 목록", description = "내가 속한 팀 중 팀원이 2명 이상인 프로젝트. 최근 합류 먼저.")
    @GetMapping
    public List<WorkspaceSummaryResponse> myWorkspaces(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return workspaceService.getMyWorkspaces(userId);
    }

    @Operation(summary = "한눈에 보기", description = "팀원·링크·모임 시간·이번 주 출석·진행 단계·할 일을 한 번에.")
    @GetMapping("/{projectId}")
    public WorkspaceResponse workspace(@PathVariable Long projectId,
                                       @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return workspaceService.getWorkspace(projectId, userId);
    }

    @Operation(summary = "링크 추가", description = "팀원 누구나. 주소는 http(s)://로 시작, 팀마다 30개까지. categoryId가 없으면 미분류.")
    @PostMapping("/{projectId}/links")
    public ResponseEntity<LinkResponse> addLink(@PathVariable Long projectId,
                                                @Valid @RequestBody LinkRequest request,
                                                @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(workspaceService.addLink(projectId, userId, request));
    }

    @Operation(summary = "링크 수정", description = "팀원 누구나. 제목·주소·카테고리를 통째로 바꾼다. 미분류로 옮기려면 categoryId = null.")
    @PutMapping("/{projectId}/links/{linkId}")
    public LinkResponse editLink(@PathVariable Long projectId, @PathVariable Long linkId,
                                 @Valid @RequestBody LinkRequest request,
                                 @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return workspaceService.editLink(projectId, linkId, userId, request);
    }

    @Operation(summary = "링크 삭제", description = "팀원 누구나.")
    @DeleteMapping("/{projectId}/links/{linkId}")
    public ResponseEntity<Void> deleteLink(@PathVariable Long projectId, @PathVariable Long linkId,
                                           @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        workspaceService.deleteLink(projectId, linkId, userId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "링크 카테고리 만들기", description = "팀원 누구나. 이름 20자, 팀 안에서 중복 불가, 팀마다 10개까지.")
    @PostMapping("/{projectId}/link-categories")
    public ResponseEntity<LinkCategoryResponse> addLinkCategory(@PathVariable Long projectId,
                                                                @Valid @RequestBody LinkCategoryRequest request,
                                                                @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(linkCategoryService.add(projectId, userId, request));
    }

    @Operation(summary = "링크 카테고리 이름 바꾸기", description = "팀원 누구나.")
    @PutMapping("/{projectId}/link-categories/{categoryId}")
    public LinkCategoryResponse renameLinkCategory(@PathVariable Long projectId, @PathVariable Long categoryId,
                                                   @Valid @RequestBody LinkCategoryRequest request,
                                                   @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return linkCategoryService.rename(projectId, categoryId, userId, request);
    }

    @Operation(summary = "링크 카테고리 삭제", description = "팀원 누구나. 안에 있던 링크는 미분류로 옮긴다.")
    @DeleteMapping("/{projectId}/link-categories/{categoryId}")
    public ResponseEntity<Void> deleteLinkCategory(@PathVariable Long projectId, @PathVariable Long categoryId,
                                                   @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        linkCategoryService.delete(projectId, categoryId, userId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "오늘 체크인", description = "하루 한 번. 이미 했으면 그 기록을 그대로 돌려준다.")
    @PostMapping("/{projectId}/attendance")
    public AttendanceResponse.Record checkIn(@PathVariable Long projectId,
                                             @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return workspaceService.checkIn(projectId, userId);
    }

    @Operation(summary = "팀 가능 시간", description = "팀원 전원의 주간 가능 시간. 아직 안 적은 팀원은 slots = null.")
    @GetMapping("/{projectId}/availability")
    public AvailabilityResponse availability(@PathVariable Long projectId,
                                             @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return workspaceService.getAvailability(projectId, userId);
    }

    @Operation(summary = "내 가능 시간 저장", description = "slots: '0'/'1' 105글자 (요일 7 × 9~23시 15칸, 칸 = 요일×15 + (시−9), 월=0).")
    @PutMapping("/{projectId}/availability/me")
    public ResponseEntity<Void> updateMyAvailability(@PathVariable Long projectId,
                                                     @Valid @RequestBody AvailabilityUpdateRequest request,
                                                     @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        workspaceService.updateMyAvailability(projectId, userId, request);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "모임 추가", description = "팀장만. 첫 모임 날짜(이번 주나 다음 주)와 매주/한 번만. 정해진 모임과 겹치면 409.")
    @PostMapping("/{projectId}/meetings")
    public ResponseEntity<Void> createMeeting(@PathVariable Long projectId,
                                              @Valid @RequestBody MeetingCreateRequest request,
                                              @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        meetingService.create(projectId, userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @Operation(summary = "모임 삭제", description = "팀장만. skipDate가 있으면 그날만 삭제하고, 없으면 앞으로의 모임을 모두 삭제한다. 끝난 모임은 그대로 남는다.")
    @DeleteMapping("/{projectId}/meetings/{meetingId}")
    public ResponseEntity<Void> removeMeeting(@PathVariable Long projectId, @PathVariable Long meetingId,
                                              @RequestParam(required = false) LocalDate skipDate,
                                              @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        meetingService.remove(projectId, meetingId, userId, skipDate);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "진행 단계 저장", description = "팀장만. 단계 목록(2~10개, 이름 1~20자)과 지금 단계 번호(0부터)를 통째로 저장한다.")
    @PutMapping("/{projectId}/progress")
    public ProgressResponse updateProgress(@PathVariable Long projectId,
                                           @Valid @RequestBody ProgressUpdateRequest request,
                                           @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return workspaceService.updateProgress(projectId, userId, request);
    }

    @Operation(summary = "할 일 만들기", description = "팀원 누구나. 제목 50자, 담당자(팀원)·마감일은 없어도 됨. 팀마다 100개까지.")
    @PostMapping("/{projectId}/tasks")
    public ResponseEntity<TaskResponse> addTask(@PathVariable Long projectId,
                                                @Valid @RequestBody TaskCreateRequest request,
                                                @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(workspaceService.addTask(projectId, userId, request));
    }

    @Operation(summary = "할 일 수정", description = "팀원 누구나. 제목·담당자·마감일을 통째로 바꾼다 (상태는 그대로). 담당자·마감일을 비우려면 null.")
    @PutMapping("/{projectId}/tasks/{taskId}")
    public TaskResponse editTask(@PathVariable Long projectId, @PathVariable Long taskId,
                                 @Valid @RequestBody TaskUpdateRequest request,
                                 @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return workspaceService.editTask(projectId, taskId, userId, request);
    }

    @Operation(summary = "할 일 상태 바꾸기", description = "팀원 누구나. status: TODO / IN_PROGRESS / DONE")
    @PatchMapping("/{projectId}/tasks/{taskId}")
    public TaskResponse changeTaskStatus(@PathVariable Long projectId, @PathVariable Long taskId,
                                         @Valid @RequestBody TaskStatusRequest request,
                                         @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return workspaceService.changeTaskStatus(projectId, taskId, userId, request);
    }

    @Operation(summary = "할 일 삭제", description = "팀원 누구나.")
    @DeleteMapping("/{projectId}/tasks/{taskId}")
    public ResponseEntity<Void> deleteTask(@PathVariable Long projectId, @PathVariable Long taskId,
                                           @Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        workspaceService.deleteTask(projectId, taskId, userId);
        return ResponseEntity.noContent().build();
    }
}