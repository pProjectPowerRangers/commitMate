package com.commitmate.backend.team;

import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.team.dto.MyTeamResponse;
import com.commitmate.backend.team.dto.TeamMemberResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 팀 모듈의 입구. 다른 모듈은 TeamRepository를 직접 부르지 않고 이 서비스를 통해서만 접근한다(상세 설계 6장).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TeamService {

    private final TeamRepository teamRepository;
    private final Clock clock;  // 서울 시간 (TimeConfig). 승인 경로(LocalDateTime.now(clock))와 합류 시각 기준을 맞춤

    /** 프로젝트 등록 시 팀을 만들고 작성자를 팀장으로 등록한다 */
    @Transactional  // 클래스에 readOnly = true가 기본으로 걸려 있어서, 쓰기를 하는 메서드는 이걸 다시 붙여서 덮어씀.
    public Team createTeam(Project project, Long leaderId, SkillCategory leaderRole) {
        return createTeam(project, leaderId, leaderRole, LocalDateTime.now(clock));
    }

    /**
     * 팀장 합류 시각을 정해서 팀을 만든다. 시드 데이터용 (B-8: "7일 이상 함께한 팀"을 바로 시연하려면 과거 시각이 필요).
     * 실제 등록은 위의 createTeam(지금 시각)을 쓴다
     */
    @Transactional
    public Team createTeam(Project project, Long leaderId, SkillCategory leaderRole, LocalDateTime joinedAt) {
        return teamRepository.save(Team.createWithLeader(project, leaderId, leaderRole, joinedAt));
    }

    /** 내가 끝까지 함께한(완료된) 프로젝트 수 (B-8 프로필) */
    public long countCompletedProjects(Long userId) {
        return teamRepository.countCompletedByMemberUserId(userId);
    }

    /**
     * 승인된 지원자를 그 프로젝트 팀의 팀원으로 추가한다 (C-3 승인).
     * 팀은 프로젝트 등록 때 같이 만들어지므로 없으면 데이터가 잘못된 것 → IllegalStateException(500).
     * 이미 팀원이면 Team.addMember가 TEAM_001(409)을 던진다.
     */
    @Transactional
    public TeamMember addMember(Long projectId, Long userId, SkillCategory role, LocalDateTime now) {
        Team team = teamRepository.findByProjectId(projectId)
                .orElseThrow(() -> new IllegalStateException("프로젝트 " + projectId + "의 팀이 없습니다."));  // 결과가 Optional이라 "없을 때"를 정해야 함.
        // [공부 메모] save()를 따로 안 불러도 DB에 저장된다. 이유:
        // 1) team은 위에서 DB로 꺼냈으므로 JPA가 지켜보는 "관리 대상"이다
        // 2) team.addMember()는 자바 리스트(members)에 새 TeamMember를 넣기만 한다 (이때는 SQL 없음)
        // 3) Team.members에 cascade = ALL(계단식 폭포: 부모에 한 일이 자식에게 흘러내림)이 붙어 있어서,
        //    커밋할 때 JPA가 "리스트에 처음 보는 팀원이 있네 → 같이 저장"하고 INSERT INTO team_member를 보낸다
        // cascade가 없으면 새 팀원은 저장되지 않으므로 teamMemberRepository.save()를 따로 불러야 한다
        return team.addMember(userId, role, now);   // cascade ALL이라 save 없이 커밋 때 INSERT
    }

    /** 팀장 말고 다른 팀원이 있는지 (B-6 프로젝트 삭제 검사) */
    public boolean hasMembersBesidesLeader(Long projectId) {
        return teamRepository.findByProjectId(projectId)
                .map(Team::hasMembersBesidesLeader)
                .orElse(false);
    }

    /** 프로젝트를 지우기 전에 팀을 지운다 (B-6). 팀원은 cascade ALL이라 같이 지워진다 */
    @Transactional
    public void deleteTeam(Long projectId) {
        teamRepository.findByProjectId(projectId).ifPresent(teamRepository::delete);
    }

    /** 마이페이지 "소속 팀" (D-5). 내가 팀장인 팀 포함, 최근 합류한 팀 먼저 */
    public List<MyTeamResponse> getMyTeams(Long userId) {
        return teamRepository.findAllByMemberUserId(userId).stream()
                .map(team -> MyTeamResponse.of(team, findMember(team, userId), clock.getZone()))
                .sorted(Comparator.comparing(MyTeamResponse::joinedAt).reversed()
                        .thenComparing(MyTeamResponse::teamId, Comparator.reverseOrder()))
                .toList();
    }

    private static TeamMember findMember(Team team, Long userId) {
        return team.getMembers().stream()
                .filter(m -> m.getUserId().equals(userId))
                .findFirst()
                .orElseThrow();  // 조회 조건이 "내가 팀원인 팀"이라 항상 있다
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

    /** 이 프로젝트 팀의 팀원(팀장 포함)인지 (협업 공간 접근 검사) */
    public boolean isMember(Long projectId, Long userId) {
        return teamRepository.findByProjectId(projectId)
                .map(team -> team.hasMember(userId))
                .orElse(false);
    }

    /** 협업 공간 머리말용: 내가 이 프로젝트 팀의 팀원이면 마이페이지 "소속 팀" 한 줄과 같은 모양으로 돌려준다 */
    public Optional<MyTeamResponse> findMyTeam(Long projectId, Long userId) {
        return teamRepository.findByProjectId(projectId)
                .filter(team -> team.hasMember(userId))
                .map(team -> MyTeamResponse.of(team, findMember(team, userId), clock.getZone()));
    }
}
