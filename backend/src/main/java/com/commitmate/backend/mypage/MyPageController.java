package com.commitmate.backend.mypage;

import com.commitmate.backend.application.ApplicationService;
import com.commitmate.backend.application.dto.MyApplicationResponse;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.dto.ProjectSummaryResponse;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.team.dto.MyTeamResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.util.List;

/**
 * 마이페이지 (D-5): 내가 만든 프로젝트, 내 지원 내역, 소속 팀.
 *
 * <p>로그인한 사용자 번호는 JWT 필터(#68)가 SecurityContext에 넣은 값을 그대로 쓴다.
 * X-User-Id 헤더는 읽지 않는다 → 다른 사람 번호를 적어 보내도 남의 마이페이지를 볼 수 없다.
 * 각 목록은 그 모듈의 Service를 통해 가져온다 (다른 모듈 Repository 직접 호출 금지).
 * 화면이 다시 불러올 때마다 최신 상태가 나가므로, 다른 계정이 승인하면 다음 조회부터 바뀐 상태가 보인다.
 */
@Tag(name = "MyPage", description = "마이페이지")
@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
public class MyPageController {

    private final ProjectService projectService;
    private final ApplicationService applicationService;
    private final TeamService teamService;
    private final Clock clock;  // 응답 시각을 서울 시간(+09:00)으로 내리려고 (TimeConfig)

    @Operation(summary = "내가 만든 프로젝트", description = "내가 팀장인 프로젝트 전부. 목록 카드와 같은 모양, 최신 등록순.")
    @GetMapping("/projects")
    public List<ProjectSummaryResponse> myProjects(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return projectService.getMyProjects(userId);
    }

    @Operation(summary = "내 지원 내역", description = "내가 낸 지원서 전부(검토 중·승인·거절·취소). 최근 지원 먼저.")
    @GetMapping("/applications")
    public List<MyApplicationResponse> myApplications(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return applicationService.getMyApplications(userId);
    }

    @Operation(summary = "소속 팀", description = "내가 팀원인 팀 전부(내가 팀장인 팀 포함). 최근 합류한 팀 먼저.")
    @GetMapping("/teams")
    public List<MyTeamResponse> myTeams(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return teamService.getMyTeams(userId, clock.getZone());
    }
}
