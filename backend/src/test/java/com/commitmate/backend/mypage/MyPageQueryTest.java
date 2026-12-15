package com.commitmate.backend.mypage;

import com.commitmate.backend.application.ApplicationRepository;
import com.commitmate.backend.application.ApplicationService;
import com.commitmate.backend.application.ApprovalLocker;
import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.application.dto.MyApplicationResponse;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.dto.ProjectSummaryResponse;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.team.TeamRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.team.dto.MyTeamResponse;
import com.commitmate.backend.user.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 마이페이지 조회 (D-5). H2 + 진짜 저장소, 지원·승인은 실제 서비스(C-2·C-3)로 만든다.
 *
 * <p>팀장 A가 프로젝트 2개(P1·P2), 팀장 B가 프로젝트 1개(P3)를 만든다. 지원자 U가 세 곳에 지원한다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TimeConfig.class, ProjectService.class, SkillService.class, TeamService.class, ApplicationService.class, ApprovalLocker.class})
@DisplayName("마이페이지 조회 (D-5)")
class MyPageQueryTest {

    static final Long LEADER_A = 1000L;   // 사용자 행이 없는 팀장 id (C-2·C-3 테스트와 같은 방식)
    static final Long LEADER_B = 2000L;

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired ApplicationRepository applicationRepository;
    @Autowired ProjectService projectService;
    @Autowired ApplicationService applicationService;
    @Autowired TeamService teamService;
    @Autowired Clock clock;

    Long p1, p2, p3;
    Long applicant, other;

    Skill java;   // 프로젝트 요구 기술이자 사용자 보유 기술

    @BeforeEach
    void setUp() {
        java = new Skill("Java", SkillCategory.BACKEND);
        em.persist(java);   // project_skill이 FK로 가리키므로 프로젝트보다 먼저 저장
        p1 = saveProjectWithTeam(LEADER_A, "첫 프로젝트");
        p2 = saveProjectWithTeam(LEADER_A, "두 번째 프로젝트");
        p3 = saveProjectWithTeam(LEADER_B, "다른 팀장 프로젝트");
        applicant = saveUser("u@test.com", java);
        other = saveUser("o@test.com", java);
    }

    @Test @DisplayName("내가 만든 프로젝트: 내가 팀장인 것만, 최신 등록순, 목록 카드 모양")
    void myProjects() {
        List<ProjectSummaryResponse> mine = projectService.getMyProjects(LEADER_A);

        assertThat(mine).extracting(ProjectSummaryResponse::id).containsExactly(p2, p1);
        assertThat(mine.get(0).title()).isEqualTo("두 번째 프로젝트");
        assertThat(mine.get(0).roles()).isNotEmpty();
        assertThat(projectService.getMyProjects(applicant)).isEmpty();
    }

    @Test @DisplayName("내 지원 내역: 취소·거절까지 전부, 최근 지원 먼저, 다른 사람 지원서는 안 나옴")
    void myApplications() {
        Long a1 = apply(applicant, p1);
        Long a2 = apply(applicant, p2);
        Long a3 = apply(applicant, p3);
        apply(other, p1);
        applicationService.cancel(applicant, a1);
        applicationService.reject(LEADER_A, a2);
        em.flush();
        em.clear();

        List<MyApplicationResponse> mine = applicationService.getMyApplications(applicant);

        // 같은 시각에 지원해도 순서가 흔들리지 않게 id 역순이 2순위
        assertThat(mine).extracting(MyApplicationResponse::applicationId).containsExactly(a3, a2, a1);
        assertThat(mine).extracting(MyApplicationResponse::status)
                .containsExactly(ApplicationStatus.PENDING, ApplicationStatus.REJECTED, ApplicationStatus.CANCELED);
        MyApplicationResponse first = mine.get(0);
        assertThat(first.project().id()).isEqualTo(p3);
        assertThat(first.project().title()).isEqualTo("다른 팀장 프로젝트");
        assertThat(first.role()).isEqualTo(SkillCategory.BACKEND);
        assertThat(first.appliedAt().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
    }

    @Test @DisplayName("소속 팀: 팀장인 팀 포함, 다른 계정이 승인하면 지원 상태와 소속 팀이 바뀌어 보인다")
    void approvedByOtherAccount() {
        Long a3 = apply(applicant, p3);
        assertThat(teamService.getMyTeams(applicant)).isEmpty();

        applicationService.approve(LEADER_B, a3);   // 다른 계정(팀장 B)이 승인
        em.flush();
        em.clear();

        assertThat(applicationService.getMyApplications(applicant))
                .extracting(MyApplicationResponse::status).containsExactly(ApplicationStatus.APPROVED);
        List<MyTeamResponse> teams = teamService.getMyTeams(applicant);
        assertThat(teams).hasSize(1);
        MyTeamResponse team = teams.get(0);
        assertThat(team.project().id()).isEqualTo(p3);
        assertThat(team.myRole()).isEqualTo(SkillCategory.BACKEND);
        assertThat(team.leader()).isFalse();
        assertThat(team.memberCount()).isEqualTo(2);    // 팀장 B + 나 (내 행만 세지 않음)
        assertThat(team.joinedAt().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
    }

    @Test @DisplayName("소속 팀: 팀장은 자기가 만든 팀이 leader=true로 나온다")
    void leaderTeams() {
        List<MyTeamResponse> teams = teamService.getMyTeams(LEADER_A);

        assertThat(teams).extracting(t -> t.project().id()).containsExactlyInAnyOrder(p1, p2);
        assertThat(teams).allMatch(MyTeamResponse::leader);
        assertThat(teams).allMatch(t -> t.memberCount() == 1);
    }

    Long apply(Long userId, Long projectId) {
        return applicationService.apply(userId, projectId, new ApplicationCreateRequest(SkillCategory.BACKEND, "같이 하고 싶어요"))
                .applicationId();
    }

    Long saveUser(String email, Skill skill) {
        User user = new User(email, "encoded-password", "테스트");
        user.addSkill(skill, 2);
        em.persist(user);
        return user.getId();
    }

    /** 실제 등록처럼 프로젝트와 팀(팀장 포함)을 같이 저장한다. BACKEND 3자리 중 팀장이 1자리 */
    Long saveProjectWithTeam(Long leaderId, String title) {
        LocalDate deadline = LocalDate.now(clock).plusDays(7);
        Project project = Project.builder()
                .leaderId(leaderId)
                .title(title)
                .description("팀 빌딩 서비스")
                .fields(Set.of(ProjectField.WEB))
                .deadline(deadline)
                .startDate(deadline.plusDays(1))
                .endDate(deadline.plusDays(30))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(SkillCategory.BACKEND, 3);
        project.addSkill(java, true, 2);
        project.assignLeaderRole(SkillCategory.BACKEND);
        projectRepository.save(project);
        teamRepository.save(Team.createWithLeader(project, leaderId, SkillCategory.BACKEND, LocalDateTime.now(clock)));
        return project.getId();
    }
}
