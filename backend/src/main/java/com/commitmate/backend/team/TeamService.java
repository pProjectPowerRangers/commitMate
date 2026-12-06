package com.commitmate.backend.team;

import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.team.dto.TeamMemberResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/**
 * 팀 모듈의 입구. 다른 모듈은 TeamRepository를 직접 부르지 않고 이 서비스를 통해서만 접근한다(상세 설계 6장).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TeamService {

    private final TeamRepository teamRepository;

    /** 프로젝트 등록 시 팀을 만들고 작성자를 팀장으로 등록한다 */
    @Transactional
    public Team createTeam(Project project, Long leaderId, SkillCategory leaderRole) {
        return teamRepository.save(Team.createWithLeader(project, leaderId, leaderRole, LocalDateTime.now()));
    }

    /** 현재 팀 구성. 팀장이 맨 앞, 나머지는 합류 순 */
    public List<TeamMemberResponse> getMembers(Long projectId) {
        return teamRepository.findByProjectId(projectId)
                .map(team -> team.getMembers().stream()
                        .sorted(Comparator.comparing(TeamMember::isLeader).reversed()
                                .thenComparing(TeamMember::getJoinedAt))
                        .map(TeamMemberResponse::from)
                        .toList())
                .orElse(List.of());
    }
}
