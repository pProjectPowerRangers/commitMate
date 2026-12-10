package com.commitmate.backend.team.dto;

import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.team.TeamMember;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * 마이페이지 "소속 팀" 한 줄 (D-5). GET /api/users/me/teams
 *
 * <p>내가 팀장인 팀도 포함한다(leader = true). 승인되어 들어간 팀은 leader = false.
 */
public record MyTeamResponse(
        Long teamId,
        ProjectInfo project,
        SkillCategory myRole,
        boolean leader,
        OffsetDateTime joinedAt,     // "2026-12-08T14:10:00+09:00"
        int memberCount              // 팀장 포함 현재 팀원 수
) {

    /** 트랜잭션 안에서 불러야 한다 (team.project·members가 LAZY) */
    public static MyTeamResponse of(Team team, TeamMember me, ZoneId zone) {
        Project project = team.getProject();
        return new MyTeamResponse(
                team.getId(),
                new ProjectInfo(project.getId(), project.getTitle(), project.getStatus(),
                        project.getStartDate(), project.getEndDate()),
                me.getRole(),
                me.isLeader(),
                me.getJoinedAt().atZone(zone).toOffsetDateTime(),
                team.getMembers().size());
    }

    public record ProjectInfo(Long id, String title, ProjectStatus status, LocalDate startDate, LocalDate endDate) {
    }
}
