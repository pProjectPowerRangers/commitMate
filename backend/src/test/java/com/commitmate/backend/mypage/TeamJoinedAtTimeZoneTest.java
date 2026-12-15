package com.commitmate.backend.mypage;

import com.commitmate.backend.application.ApplicationService;
import com.commitmate.backend.application.ApprovalLocker;
import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.dto.ProjectCreateRequest;
import com.commitmate.backend.project.dto.ProjectCreateRequest.RoleRequest;
import com.commitmate.backend.project.dto.ProjectCreateRequest.SkillRequest;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.team.dto.MyTeamResponse;
import com.commitmate.backend.user.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 합류 시각 저장 기준 (D-5 리뷰). 서버 기본 시간대가 UTC여도 팀장 합류(프로젝트 등록)와
 * 팀원 합류(승인)가 모두 서울 시각으로 저장되어 마이페이지 "최근 합류순"이 맞아야 한다.
 *
 * <p>팀 생성은 실제 등록 경로(ProjectService.create), 팀원 합류는 실제 승인 경로(ApplicationService.approve)를 쓴다.
 * 시각은 테스트가 움직이는 서울 Clock으로 고정한다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, ProjectService.class, SkillService.class, TeamService.class, ApplicationService.class, ApprovalLocker.class,
        TeamJoinedAtTimeZoneTest.ClockConfig.class})
@DisplayName("합류 시각은 서버 시간대와 무관하게 서울 시각으로 저장된다")
class TeamJoinedAtTimeZoneTest {

    static final Long LEADER_B = 2000L;
    static final ZoneId SEOUL = TimeConfig.SEOUL;

    @TestConfiguration
    static class ClockConfig {
        @Bean
        MovableClock clock() {
            return new MovableClock(Instant.parse("2026-12-07T23:00:00Z"));  // 서울 12/8 08:00
        }
    }

    @Autowired EntityManager em;
    @Autowired MovableClock clock;
    @Autowired ProjectService projectService;
    @Autowired ApplicationService applicationService;
    @Autowired TeamService teamService;

    TimeZone originalZone;
    Long skillId;
    Long user;

    @BeforeEach
    void setUp() {
        originalZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));   // UTC 서버 흉내
        clock.set(Instant.parse("2026-12-07T23:00:00Z"));   // 서울 12/8 08:00

        Skill java = new Skill("Java", SkillCategory.BACKEND);
        em.persist(java);
        skillId = java.getId();
        User u = new User("u@test.com", "encoded-password", "테스트");
        u.addSkill(java, 2);
        em.persist(u);
        user = u.getId();
    }

    @AfterEach
    void restoreZone() {
        TimeZone.setDefault(originalZone);
    }

    @Test
    @DisplayName("등록 경로의 팀장 합류 시각이 서울 시각으로 저장되고, 승인 합류와 최근순 정렬이 맞다")
    void leaderAndApprovedJoinedAtUseSeoulClock() {
        // 08:00 서울: 팀장 B가 P2 등록, 09:00 서울: U가 지원하고 B가 승인
        Long p2 = projectService.create(LEADER_B, request("B의 프로젝트"));
        clock.set(Instant.parse("2026-12-08T00:00:00Z"));   // 서울 09:00
        Long applicationId = applicationService.apply(user, p2,
                new ApplicationCreateRequest(SkillCategory.BACKEND, "같이 하고 싶어요")).applicationId();
        applicationService.approve(LEADER_B, applicationId);

        // 10:00 서울(UTC 01:00): U가 직접 P1 등록 → 팀장으로 합류
        clock.set(Instant.parse("2026-12-08T01:00:00Z"));
        Long p1 = projectService.create(user, request("U의 프로젝트"));
        em.flush();
        em.clear();

        List<MyTeamResponse> teams = teamService.getMyTeams(user);

        // 서버 시간대(UTC)로 저장했다면 팀장 합류가 01:00으로 저장되어 승인 합류(09:00)보다 뒤로 밀린다
        assertThat(teams).extracting(t -> t.project().id()).containsExactly(p1, p2);
        assertThat(teams.get(0).leader()).isTrue();
        assertThat(teams.get(0).joinedAt()).isEqualTo(OffsetDateTime.parse("2026-12-08T10:00:00+09:00"));
        assertThat(teams.get(1).leader()).isFalse();
        assertThat(teams.get(1).joinedAt()).isEqualTo(OffsetDateTime.parse("2026-12-08T09:00:00+09:00"));

        List<MyTeamResponse> leaderTeams = teamService.getMyTeams(LEADER_B);
        assertThat(leaderTeams.get(0).joinedAt()).isEqualTo(OffsetDateTime.parse("2026-12-08T08:00:00+09:00"));
    }

    ProjectCreateRequest request(String title) {
        LocalDate deadline = LocalDate.of(2026, 12, 15);
        return new ProjectCreateRequest(
                title, "팀 빌딩 서비스",
                Set.of(ProjectField.WEB),
                deadline, deadline.plusDays(1), deadline.plusDays(30),
                10, Set.of(TimeSlot.WEEKEND),
                SkillCategory.BACKEND,
                List.of(new RoleRequest(SkillCategory.BACKEND, 3)),
                List.of(new SkillRequest(skillId, true, 2)));
    }

    /** 테스트에서 "지금"을 옮길 수 있는 서울 Clock */
    static class MovableClock extends Clock {
        private Instant now;

        MovableClock(Instant now) { this.now = now; }

        void set(Instant now) { this.now = now; }

        @Override public ZoneId getZone() { return SEOUL; }

        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }

        @Override public Instant instant() { return now; }
    }
}
