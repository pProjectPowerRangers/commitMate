package com.commitmate.backend.collab.dto;

import com.commitmate.backend.team.dto.MyTeamResponse;

import java.util.List;

/** 협업 공간 "한눈에 보기" 한 번에 (GET /api/workspaces/{projectId}) */
public record WorkspaceResponse(
        MyTeamResponse.ProjectInfo project,
        Long myUserId,
        boolean leader,
        List<MemberResponse> members,      // 팀장 먼저, 나머지는 합류 순
        List<LinkResponse> links,          // 추가한 순
        List<LinkCategoryResponse> linkCategories, // 만든 순
        List<MeetingResponse> meetings,    // 지난 모임 포함 (달력). 남은 모임은 nextDate가 있는 것
        AttendanceResponse attendance,
        ProgressResponse progress,         // 저장한 적 없으면 기본 6단계, currentIndex 0
        List<TaskResponse> tasks           // 만든 순
) {
}