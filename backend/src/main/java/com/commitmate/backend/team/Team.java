package com.commitmate.backend.team;

import com.commitmate.backend.common.BaseEntity;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.project.Project;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 팀 (프로젝트와 1:1, 프로젝트 등록 시 함께 생성).
 *
 * <p>Project에 합치지 않는 이유: 모집(project 모듈)과 협업(team 모듈)의 경계를 나누기 위해서(상세 설계 6장).
 * 생성일은 BaseEntity.createdAt.
 */
@Entity
@Table(name = "team")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Team extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, unique = true)
    private Project project;

    @OneToMany(mappedBy = "team", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<TeamMember> members = new ArrayList<>();

    private Team(Project project) {
        this.project = Objects.requireNonNull(project, "project");
    }

    /** 팀을 만들고 작성자를 팀장으로 등록한다. now는 테스트에서 시간을 고정하려고 밖에서 받는다 */
    public static Team createWithLeader(Project project, Long leaderId, SkillCategory leaderRole, LocalDateTime now) {
        Team team = new Team(project);
        team.members.add(TeamMember.leader(team, leaderId, leaderRole, now));
        return team;
    }

    /**
     * 승인된 지원자를 팀원으로 추가한다 (서연 C-3에서 사용).
     * 이미 팀원(팀장 포함)이면 409 ALREADY_MEMBER. 먼저 막지 않으면 (team_id, user_id) 유니크 제약에 걸려 500이 난다.
     */
    public TeamMember addMember(Long userId, SkillCategory role, LocalDateTime now) {
        if (hasMember(userId)) {
            throw new TeamException(TeamErrorCode.ALREADY_MEMBER);
        }
        TeamMember member = TeamMember.member(this, userId, role, now);
        members.add(member);
        return member;
    }

    /** 팀장 말고 다른 팀원이 있는지 (B-6 삭제 검사: 있으면 409 PROJECT_013) */
    public boolean hasMembersBesidesLeader() {
        return members.stream().anyMatch(m -> !m.isLeader());
    }

    /** 이미 이 팀의 팀원(팀장 포함)인지 */
    public boolean hasMember(Long userId) {
        return members.stream().anyMatch(m -> m.getUserId().equals(userId));
    }
}
