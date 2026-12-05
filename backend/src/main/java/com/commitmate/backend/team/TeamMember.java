package com.commitmate.backend.team;

import com.commitmate.backend.skill.SkillCategory;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 팀원. (team, user) 유니크: 한 사람은 한 팀에 한 번만.
 */
@Entity
@Table(
        name = "team_member",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_team_member_team_user",
                columnNames = {"team_id", "user_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TeamMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "team_id", nullable = false)
    private Team team;

    // TODO(A-1 머지 후): @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id") User user 로 교체
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SkillCategory role;

    @Column(nullable = false)
    private boolean leader;

    @Column(name = "joined_at", nullable = false)
    private LocalDateTime joinedAt;

    private TeamMember(Team team, Long userId, SkillCategory role, boolean leader, LocalDateTime joinedAt) {
        this.team = Objects.requireNonNull(team, "team");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.role = Objects.requireNonNull(role, "role");
        this.leader = leader;
        this.joinedAt = Objects.requireNonNull(joinedAt, "joinedAt");
    }

    static TeamMember leader(Team team, Long userId, SkillCategory role, LocalDateTime now) {
        return new TeamMember(team, userId, role, true, now);
    }

    static TeamMember member(Team team, Long userId, SkillCategory role, LocalDateTime now) {
        return new TeamMember(team, userId, role, false, now);
    }
}
