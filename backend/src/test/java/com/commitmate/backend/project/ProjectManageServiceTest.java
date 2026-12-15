package com.commitmate.backend.project;

import com.commitmate.backend.application.Application;
import com.commitmate.backend.application.ApplicationRepository;
import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.application.ProjectApplicationsAdapter;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.dto.ProjectCreateRequest.RoleRequest;
import com.commitmate.backend.project.dto.ProjectCreateRequest.SkillRequest;
import com.commitmate.backend.project.dto.ProjectDetailResponse;
import com.commitmate.backend.project.dto.ProjectStatusResponse;
import com.commitmate.backend.project.dto.ProjectUpdateRequest;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.team.TeamRepository;
import com.commitmate.backend.team.TeamService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 프로젝트 수정·삭제·상태 변경·자동 마감 서비스 테스트 (B-6). H2 + 진짜 저장소.
 *
 * <p>"오늘"은 2026-12-10(서울)로 고정한다 → 자동 마감 테스트가 날짜에 따라 흔들리지 않는다.
 * 프로젝트: 팀장(BACKEND) 포함 BACKEND 2자리(1/2)·FRONTEND 1자리(0/1), 마감일 12/17.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, ProjectService.class, SkillService.class, TeamService.class,
        ProjectManageService.class, ProjectApplicationsAdapter.class, ProjectManageServiceTest.FixedClock.class})
@DisplayName("프로젝트 수정·삭제·상태 변경 (B-6)")
class ProjectManageServiceTest {

    static final Long LEADER = 1000L;
    static final Long OTHER = 2000L;
    static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(ZonedDateTime.of(TODAY.atTime(12, 0), TimeConfig.SEOUL).toInstant(), TimeConfig.SEOUL);
        }
    }

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired ApplicationRepository applicationRepository;
    @Autowired ProjectManageService projectManageService;
    @Autowired Clock clock;

    Long javaId, springId, dockerId;   // 저장해 둔 기술 번호. 요청에는 번호로 보낸다
    Long projectId;

    @BeforeEach
    void setUp() {
        javaId = saveSkill("Java");
        springId = saveSkill("Spring Boot");
        dockerId = saveSkill("Docker");
        projectId = saveProjectWithTeam(TODAY.plusDays(7));
    }

    /** project_skill이 FK로 가리키므로 기술을 먼저 저장한다 */
    Long saveSkill(String name) {
        Skill skill = new Skill(name, SkillCategory.BACKEND);
        em.persist(skill);
        return skill.getId();
    }

    /** ProjectService.create처럼 프로젝트와 팀(팀장 포함)을 같이 저장한다 */
    Long saveProjectWithTeam(LocalDate deadline) {
        Project project = Project.builder()
                .leaderId(LEADER)
                .title("CommitMate")
                .description("팀 빌딩 서비스")
                .fields(Set.of(ProjectField.WEB))
                .deadline(deadline)
                .startDate(deadline.plusDays(1))
                .endDate(deadline.plusDays(30))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(SkillCategory.BACKEND, 2);
        project.addRole(SkillCategory.FRONTEND, 1);
        project.addSkill(em.find(Skill.class, javaId), true, 2);
        project.assignLeaderRole(SkillCategory.BACKEND);
        projectRepository.save(project);
        teamRepository.save(Team.createWithLeader(project, LEADER, SkillCategory.BACKEND, LocalDateTime.now(clock)));
        return project.getId();
    }

    /** 검토 중(PENDING) 지원서를 바로 저장한다 (지원 규칙은 C-2 테스트 몫이라 여기서는 생략) */
    Long saveApplication(Long projectId, SkillCategory role, Long applicantId) {
        Project project = projectRepository.findById(projectId).orElseThrow();
        Application application = Application.submit(project, project.findRole(role).orElseThrow(),
                applicantId, "같이 하고 싶어요", LocalDateTime.now(clock));
        em.persist(application);
        return application.getId();
    }

    ProjectUpdateRequest updateRequest(List<RoleRequest> roles, List<SkillRequest> skills) {
        LocalDate deadline = TODAY.plusDays(10);
        return new ProjectUpdateRequest("새 제목", "새 설명", Set.of(ProjectField.AI, ProjectField.WEB),
                deadline, deadline.plusDays(1), deadline.plusDays(60), 8, Set.of(TimeSlot.WEEKDAY_EVENING),
                roles, skills);
    }

    void flushAndClear() {
        em.flush();
        em.clear();
    }

    Project project() {
        return projectRepository.findById(projectId).orElseThrow();
    }

    ApplicationStatus statusOf(Long applicationId) {
        return applicationRepository.findById(applicationId).orElseThrow().getStatus();
    }

    @Nested @DisplayName("수정 (PUT)")
    class Update {

        @Test @DisplayName("성공: 기본 정보·기술·역할이 DB에 반영된다 (기술 교체·정원 변경·역할 추가·빈 역할 삭제)")
        void success() {
            ProjectDetailResponse res = projectManageService.update(LEADER, projectId, updateRequest(
                    List.of(new RoleRequest(SkillCategory.BACKEND, 3), new RoleRequest(SkillCategory.UI_UX, 1)),
                    List.of(new SkillRequest(javaId, true, 3), new SkillRequest(dockerId, false, null))));
            flushAndClear();

            assertThat(res.title()).isEqualTo("새 제목");
            Project saved = project();
            assertThat(saved.getWeeklyHours()).isEqualTo(8);
            assertThat(saved.getFields()).containsExactlyInAnyOrder(ProjectField.AI, ProjectField.WEB);
            assertThat(saved.getSkills())
                    .extracting(ProjectSkill::getSkillId, ProjectSkill::isRequired, ProjectSkill::getRequiredLevel)
                    .containsExactlyInAnyOrder(tuple(javaId, true, 3), tuple(dockerId, false, ProjectSkill.DEFAULT_LEVEL));
            assertThat(saved.getRoles())
                    .extracting(ProjectRole::getRole, ProjectRole::getCapacity, ProjectRole::getFilled)
                    .containsExactlyInAnyOrder(tuple(SkillCategory.BACKEND, 3, 1), tuple(SkillCategory.UI_UX, 1, 0));
            assertThat(saved.getStatus()).isEqualTo(ProjectStatus.RECRUITING);
        }

        @Test @DisplayName("같은 기술을 그대로 다시 보내도 유니크 제약에 안 걸린다")
        void sameSkillAgain() {
            projectManageService.update(LEADER, projectId, updateRequest(
                    List.of(new RoleRequest(SkillCategory.BACKEND, 2), new RoleRequest(SkillCategory.FRONTEND, 1)),
                    List.of(new SkillRequest(javaId, false, 1), new SkillRequest(springId, true, 2))));
            flushAndClear();

            assertThat(project().getSkills()).hasSize(2);
        }

        @Test @DisplayName("정원을 줄여 모든 역할이 차면 바로 마감되고, 남은 검토 중 지원서는 거절된다")
        void closesWhenFull() {
            Long pending = saveApplication(projectId, SkillCategory.BACKEND, 1L);

            ProjectDetailResponse res = projectManageService.update(LEADER, projectId, updateRequest(
                    List.of(new RoleRequest(SkillCategory.BACKEND, 1)),     // 팀장 1명으로 꽉 참, FRONTEND 삭제
                    List.of(new SkillRequest(javaId, true, 2))));
            flushAndClear();

            assertThat(res.status()).isEqualTo(ProjectStatus.CLOSED);
            assertThat(statusOf(pending)).isEqualTo(ApplicationStatus.REJECTED);
        }

        @Test @DisplayName("지원서가 있는 역할 삭제 → 409 PROJECT_016")
        void roleWithApplication() {
            saveApplication(projectId, SkillCategory.FRONTEND, 1L);

            assertThatThrownBy(() -> projectManageService.update(LEADER, projectId, updateRequest(
                    List.of(new RoleRequest(SkillCategory.BACKEND, 2)), List.of(new SkillRequest(javaId, true, 2)))))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.ROLE_IN_USE);
        }

        @Test @DisplayName("없는 기술 번호 → 400 PROJECT_017")
        void unknownSkill() {
            assertThatThrownBy(() -> projectManageService.update(LEADER, projectId, updateRequest(
                    List.of(new RoleRequest(SkillCategory.BACKEND, 2), new RoleRequest(SkillCategory.FRONTEND, 1)),
                    List.of(new SkillRequest(javaId, true, 2), new SkillRequest(999_999L, false, 1)))))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.SKILL_NOT_FOUND);
        }

        @Test @DisplayName("팀장 아님 → 403 PROJECT_012")
        void notLeader() {
            assertThatThrownBy(() -> projectManageService.update(OTHER, projectId, updateRequest(
                    List.of(new RoleRequest(SkillCategory.BACKEND, 2)), List.of(new SkillRequest(javaId, true, 2)))))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.NOT_LEADER);
        }

        @Test @DisplayName("없는 프로젝트 → 404 PROJECT_001")
        void notFound() {
            assertThatThrownBy(() -> projectManageService.update(LEADER, 999_999L, updateRequest(
                    List.of(new RoleRequest(SkillCategory.BACKEND, 2)), List.of(new SkillRequest(javaId, true, 2)))))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.PROJECT_NOT_FOUND);
        }
    }

    @Nested @DisplayName("삭제 (DELETE)")
    class Delete {

        @Test @DisplayName("성공: 프로젝트·팀·지원서가 모두 지워진다")
        void success() {
            Long applicationId = saveApplication(projectId, SkillCategory.FRONTEND, 1L);
            flushAndClear();

            projectManageService.delete(LEADER, projectId);
            flushAndClear();

            assertThat(projectRepository.findById(projectId)).isEmpty();
            assertThat(teamRepository.findByProjectId(projectId)).isEmpty();
            assertThat(applicationRepository.findById(applicationId)).isEmpty();
        }

        @Test @DisplayName("팀장 말고 팀원이 있으면 → 409 PROJECT_013")
        void hasMembers() {
            Team team = teamRepository.findByProjectId(projectId).orElseThrow();
            team.addMember(1L, SkillCategory.FRONTEND, LocalDateTime.now(clock));
            flushAndClear();

            assertThatThrownBy(() -> projectManageService.delete(LEADER, projectId))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.HAS_MEMBERS);
        }

        @Test @DisplayName("팀장 아님 → 403 PROJECT_012")
        void notLeader() {
            assertThatThrownBy(() -> projectManageService.delete(OTHER, projectId))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.NOT_LEADER);
        }
    }

    @Nested @DisplayName("상태 변경 (PATCH)")
    class ChangeStatus {

        @Test @DisplayName("마감 → 시작 → 완료. 마감 때 검토 중 지원서가 거절되고 완료 시각이 남는다")
        void inOrder() {
            Long pending = saveApplication(projectId, SkillCategory.FRONTEND, 1L);

            ProjectStatusResponse closed = projectManageService.changeStatus(LEADER, projectId, ProjectStatus.CLOSED);
            ProjectStatusResponse started = projectManageService.changeStatus(LEADER, projectId, ProjectStatus.IN_PROGRESS);
            ProjectStatusResponse completed = projectManageService.changeStatus(LEADER, projectId, ProjectStatus.COMPLETED);
            flushAndClear();

            assertThat(closed.autoRejectedCount()).isEqualTo(1);
            assertThat(started.status()).isEqualTo(ProjectStatus.IN_PROGRESS);
            assertThat(completed.autoRejectedCount()).isZero();
            assertThat(statusOf(pending)).isEqualTo(ApplicationStatus.REJECTED);
            assertThat(project().getStatus()).isEqualTo(ProjectStatus.COMPLETED);
            assertThat(project().getCompletedAt()).isEqualTo(LocalDateTime.now(clock));
        }

        @Test @DisplayName("모집 중에 바로 시작 → 409 PROJECT_014")
        void startWhileRecruiting() {
            assertThatThrownBy(() -> projectManageService.changeStatus(LEADER, projectId, ProjectStatus.IN_PROGRESS))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.INVALID_STATUS_TRANSITION);
        }

        @Test @DisplayName("RECRUITING으로 되돌리기 → 409 PROJECT_014")
        void backToRecruiting() {
            assertThatThrownBy(() -> projectManageService.changeStatus(LEADER, projectId, ProjectStatus.RECRUITING))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.INVALID_STATUS_TRANSITION);
        }

        @Test @DisplayName("이미 마감인데 또 마감 → 409 PROJECT_011")
        void closeTwice() {
            projectManageService.changeStatus(LEADER, projectId, ProjectStatus.CLOSED);

            assertThatThrownBy(() -> projectManageService.changeStatus(LEADER, projectId, ProjectStatus.CLOSED))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.NOT_RECRUITING);
        }

        @Test @DisplayName("팀장 아님 → 403 PROJECT_012")
        void notLeader() {
            assertThatThrownBy(() -> projectManageService.changeStatus(OTHER, projectId, ProjectStatus.CLOSED))
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.NOT_LEADER);
        }
    }

    @Nested @DisplayName("자동 마감 (매일 자정)")
    class CloseExpired {

        @Test @DisplayName("마감일이 어제면 마감 + 검토 중 지원서 거절, 오늘이면 그대로 모집 중")
        void closesOnlyPassed() {
            Long yesterday = saveProjectWithTeam(TODAY.minusDays(1));
            Long today = saveProjectWithTeam(TODAY);
            Long pending = saveApplication(yesterday, SkillCategory.FRONTEND, 1L);

            int closed = projectManageService.closeExpiredProjects();
            flushAndClear();

            assertThat(closed).isEqualTo(1);
            assertThat(projectRepository.findById(yesterday).orElseThrow().getStatus()).isEqualTo(ProjectStatus.CLOSED);
            assertThat(projectRepository.findById(today).orElseThrow().getStatus()).isEqualTo(ProjectStatus.RECRUITING);
            assertThat(project().getStatus()).isEqualTo(ProjectStatus.RECRUITING);     // 마감일 12/17
            assertThat(statusOf(pending)).isEqualTo(ApplicationStatus.REJECTED);
        }
    }
}
