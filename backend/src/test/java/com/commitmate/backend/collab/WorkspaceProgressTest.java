package com.commitmate.backend.collab;

import com.commitmate.backend.collab.dto.ProgressResponse;
import com.commitmate.backend.collab.dto.ProgressUpdateRequest;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.team.TeamRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserService;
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
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 협업 공간 진행 단계 (F14). H2 + 진짜 저장소, 시계는 WorkspaceServiceTest와 같다.
 * 팀장 민준 + 팀원 하은이 있는 프로젝트 P, 그리고 이 팀이 아닌 외부인.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TeamService.class, UserService.class, SkillService.class, WorkspaceService.class,
        WorkspaceServiceTest.ClockConfig.class})
@DisplayName("협업 공간 진행 단계")
class WorkspaceProgressTest {

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired TeamService teamService;
    @Autowired WorkspaceService workspaceService;
    @Autowired Clock clock;

    Long leader, member, outsider;
    Long p;

    @BeforeEach
    void setUp() {
        leader = saveUser("leader@test.com", "김민준");
        member = saveUser("member@test.com", "최하은");
        outsider = saveUser("out@test.com", "외부인");
        p = saveProjectWithTeam(leader, "캠퍼스 중고마켓 웹");
        teamService.addMember(p, member, SkillCategory.FRONTEND, LocalDateTime.now(clock));
        em.flush();
        em.clear();
    }

    @Test @DisplayName("저장한 적 없으면 기본 6단계의 첫 단계")
    void defaultProgress() {
        ProgressResponse progress = workspaceService.getWorkspace(p, member).progress();

        assertThat(progress.stages()).containsExactly("기획·분석", "설계", "디자인", "개발", "테스트·배포", "완료");
        assertThat(progress.currentIndex()).isZero();
    }

    @Test @DisplayName("팀장이 저장하면 팀원에게 보이고, 다시 저장하면 목록이 통째로 바뀐다")
    void leaderSaves() {
        workspaceService.updateProgress(p, leader, new ProgressUpdateRequest(List.of("기획", "설계", "개발", "완료"), 2));
        em.flush();
        em.clear();

        ProgressResponse saved = workspaceService.getWorkspace(p, member).progress();
        assertThat(saved.stages()).containsExactly("기획", "설계", "개발", "완료");
        assertThat(saved.currentIndex()).isEqualTo(2);

        // 개수를 줄이고 순서를 바꿔 다시 저장: 예전 단계가 남거나 순서가 섞이면 안 된다
        workspaceService.updateProgress(p, leader, new ProgressUpdateRequest(List.of("개발", "배포"), 1));
        em.flush();
        em.clear();

        ProgressResponse changed = workspaceService.getWorkspace(p, member).progress();
        assertThat(changed.stages()).containsExactly("개발", "배포");
        assertThat(changed.currentIndex()).isEqualTo(1);
    }

    @Test @DisplayName("팀원이 바꾸면 403 COLLAB_008, 다른 팀 사람이면 403 COLLAB_001")
    void onlyLeader() {
        ProgressUpdateRequest request = new ProgressUpdateRequest(List.of("기획", "개발"), 1);

        assertThatThrownBy(() -> workspaceService.updateProgress(p, member, request))
                .isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.STAGE_LEADER_ONLY);
        assertThatThrownBy(() -> workspaceService.updateProgress(p, outsider, request))
                .isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.NOT_TEAM_MEMBER);
    }

    @Test @DisplayName("규칙을 어기면 400 COLLAB_009이고 아무것도 저장되지 않는다")
    void invalidNotSaved() {
        assertThatThrownBy(() -> workspaceService.updateProgress(p, leader, new ProgressUpdateRequest(List.of("하나"), 0)))
                .isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.INVALID_PROGRESS);
        em.flush();
        em.clear();

        ProgressResponse progress = workspaceService.getWorkspace(p, member).progress();
        assertThat(progress.stages()).hasSize(6);
        assertThat(progress.currentIndex()).isZero();
    }

    // ---------- 도우미 (WorkspaceServiceTest와 같음) ----------

    Long saveUser(String email, String name) {
        User user = new User(email, "encoded-password", name);
        em.persist(user);
        return user.getId();
    }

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
        project.addRole(SkillCategory.FRONTEND, 1);
        Skill required = new Skill("Req-" + title, SkillCategory.BACKEND);
        em.persist(required);   // project_skill이 FK로 가리키므로 먼저 저장
        project.addSkill(required, true, 2);
        project.assignLeaderRole(SkillCategory.BACKEND);
        projectRepository.save(project);
        teamRepository.save(Team.createWithLeader(project, leaderId, SkillCategory.BACKEND, LocalDateTime.now(clock)));
        return project.getId();
    }
}