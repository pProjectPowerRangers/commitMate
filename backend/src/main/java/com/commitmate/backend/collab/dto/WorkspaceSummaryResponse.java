package com.commitmate.backend.collab.dto;

import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.team.dto.MyTeamResponse;

import java.util.List;

/** 협업 공간 목록 카드 한 장 (GET /api/workspaces) */
public record WorkspaceSummaryResponse(
        MyTeamResponse.ProjectInfo project,
        boolean leader,
        SkillCategory myRole,
        List<MemberResponse> members,
        int todayCheckedIn,
        int linkCount,
        List<MeetingResponse> meetings,    // 남은 모임만, 가까운 순
        int missingAvailabilityCount       // 가능 시간을 아직 안 적은 팀원 수
) {
}
