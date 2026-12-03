package com.commitmate.backend.team;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.skill.SkillCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Team 도메인 규칙 단위 테스트 (DB 없이 돈다) */
class TeamTest {

    private static final Long LEADER_ID = 1L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 2, 12, 0);

    private static Team newTeam() {
        Project project = Project.builder()
                .leaderId(LEADER_ID)
                .title("CommitMate")
                .description("팀 빌딩 서비스")
                .fields(Set.of(ProjectField.WEB))
                .deadline(LocalDate.of(2026, 12, 10))
                .startDate(LocalDate.of(2026, 12, 14))
                .endDate(LocalDate.of(2027, 1, 31))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        return Team.createWithLeader(project, LEADER_ID, SkillCategory.BACKEND, NOW);
    }

    @Test
    @DisplayName("팀원을 추가하면 hasMember가 true")
    void addMember() {
        Team team = newTeam();

        team.addMember(2L, SkillCategory.FRONTEND, NOW);

        assertThat(team.hasMember(2L)).isTrue();
        assertThat(team.getMembers()).hasSize(2);
    }

    @Test
    @DisplayName("이미 팀원인 사람을 다시 추가하면 TEAM_001 (유니크 제약 500 대신 409)")
    void alreadyMember() {
        Team team = newTeam();
        team.addMember(2L, SkillCategory.FRONTEND, NOW);

        assertThatThrownBy(() -> team.addMember(2L, SkillCategory.FRONTEND, NOW))
                .isInstanceOf(TeamException.class)
                .extracting("errorCode").isEqualTo(TeamErrorCode.ALREADY_MEMBER);
        assertThat(team.getMembers()).hasSize(2);
    }

    @Test
    @DisplayName("팀장도 팀원이라 팀원으로 다시 추가할 수 없다")
    void leaderIsMember() {
        Team team = newTeam();

        assertThat(team.hasMember(LEADER_ID)).isTrue();
        assertThatThrownBy(() -> team.addMember(LEADER_ID, SkillCategory.BACKEND, NOW))
                .extracting("errorCode").isEqualTo(TeamErrorCode.ALREADY_MEMBER);
    }
}
