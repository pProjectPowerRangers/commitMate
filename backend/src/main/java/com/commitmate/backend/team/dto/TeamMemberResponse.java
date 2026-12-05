package com.commitmate.backend.team.dto;

import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.team.TeamMember;

import java.time.LocalDateTime;

/** 현재 팀 구성에 보여줄 팀원 한 명. TODO(A-1 머지 후): 이름 추가 */
public record TeamMemberResponse(
        Long userId,
        SkillCategory role,
        boolean leader,
        LocalDateTime joinedAt
) {
    public static TeamMemberResponse from(TeamMember member) {
        return new TeamMemberResponse(member.getUserId(), member.getRole(), member.isLeader(), member.getJoinedAt());
    }
}
