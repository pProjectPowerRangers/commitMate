package com.commitmate.backend.collab;

import com.commitmate.backend.collab.dto.TaskCreateRequest;
import com.commitmate.backend.collab.dto.TaskResponse;
import com.commitmate.backend.collab.dto.TaskStatusRequest;
import com.commitmate.backend.collab.dto.TaskUpdateRequest;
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
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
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
 * 협업 공간 할 일 (F9). H2 + 진짜 저장소, 시계는 WorkspaceServiceTest와 같다.
 * 팀장 민준 + 팀원 하은의 프로젝트 P, 외부인이 팀장인 다른 프로젝트 OTHER.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TeamService.class, UserService.class, SkillService.class, WorkspaceService.class,
        WorkspaceServiceTest.ClockConfig.class})
@DisplayName("협업 공간 할 일")
class WorkspaceTaskTest {

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired TeamService teamService;
    @Autowired WorkspaceService workspaceService;
    @Autowired Clock clock;

    Long leader, member, outsider;
    Long p, other;

    @BeforeEach
    void setUp() {
        leader = saveUser("leader@test.com", "김민준");
        member = saveUser("member@test.com", "최하은");
        outsider = saveUser("out@test.com", "외부인");
        p = saveProjectWithTeam(leader, "캠퍼스 중고마켓 웹");
        other = saveProjectWithTeam(outsider, "다른 팀 프로젝트");
        teamService.addMember(p, member, SkillCategory.FRONTEND, LocalDateTime.now(clock));
        em.flush();
        em.clear();
    }

    @Test @DisplayName("만들면 TODO로 시작하고, 제목 공백을 지우고, 담당자·마감일과 함께 팀원에게 보인다")
    void addTask() {
        LocalDate due = LocalDate.now(clock).plusDays(3);

        TaskResponse created = workspaceService.addTask(p, leader, new TaskCreateRequest("  로그인 API  ", member, due));
        em.flush();
        em.clear();

        assertThat(created.status()).isEqualTo(TaskStatus.TODO);
        assertThat(created.title()).isEqualTo("로그인 API");
        List<TaskResponse> tasks = workspaceService.getWorkspace(p, member).tasks();
        assertThat(tasks).hasSize(1);
        assertThat(tasks.get(0).assigneeId()).isEqualTo(member);
        assertThat(tasks.get(0).dueDate()).isEqualTo(due);
        assertThat(tasks.get(0).createdBy()).isEqualTo(leader);
    }

    @Test @DisplayName("담당자·마감일 없이도 만들 수 있다")
    void addTaskWithoutAssigneeAndDueDate() {
        TaskResponse created = workspaceService.addTask(p, member, new TaskCreateRequest("회의록 정리", null, null));

        assertThat(created.assigneeId()).isNull();
        assertThat(created.dueDate()).isNull();
    }

    @Test @DisplayName("담당자가 이 팀 팀원이 아니면 400 COLLAB_011")
    void assigneeMustBeMember() {
        assertThatThrownBy(() -> workspaceService.addTask(p, leader, new TaskCreateRequest("배포", outsider, null)))
                .isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.INVALID_ASSIGNEE);
    }

    @Test @DisplayName("담당자가 아닌 팀원도 상태를 바꾸고, 지우면 목록에서 사라진다")
    void changeStatusAndDelete() {
        Long taskId = workspaceService.addTask(p, leader, new TaskCreateRequest("ERD", leader, null)).id();

        TaskResponse changed = workspaceService.changeTaskStatus(p, taskId, member, new TaskStatusRequest(TaskStatus.DONE));
        em.flush();
        em.clear();

        assertThat(changed.status()).isEqualTo(TaskStatus.DONE);
        assertThat(workspaceService.getWorkspace(p, member).tasks().get(0).status()).isEqualTo(TaskStatus.DONE);

        workspaceService.deleteTask(p, taskId, member);
        em.flush();
        em.clear();

        assertThat(workspaceService.getWorkspace(p, member).tasks()).isEmpty();
    }

    @Test @DisplayName("다른 팀 할 일 번호로는 바꾸거나 지울 수 없다 (404 COLLAB_010), 그 할 일은 그대로")
    void otherTeamTask() {
        Long otherTaskId = workspaceService.addTask(other, outsider, new TaskCreateRequest("남의 할 일", null, null)).id();

        assertThatThrownBy(() -> workspaceService.changeTaskStatus(p, otherTaskId, leader, new TaskStatusRequest(TaskStatus.DONE)))
                .isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.TASK_NOT_FOUND);
        assertThatThrownBy(() -> workspaceService.deleteTask(p, otherTaskId, leader))
                .isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.TASK_NOT_FOUND);
        em.flush();
        em.clear();

        List<TaskResponse> otherTasks = workspaceService.getWorkspace(other, outsider).tasks();
        assertThat(otherTasks).hasSize(1);
        assertThat(otherTasks.get(0).status()).isEqualTo(TaskStatus.TODO);
    }

    @Test @DisplayName("팀원이 아니면 만들기·바꾸기·지우기 모두 403 COLLAB_001")
    void outsider() {
        Long taskId = workspaceService.addTask(p, leader, new TaskCreateRequest("API 명세", null, null)).id();

        assertNotMember(() -> workspaceService.addTask(p, outsider, new TaskCreateRequest("몰래", null, null)));
        assertNotMember(() -> workspaceService.changeTaskStatus(p, taskId, outsider, new TaskStatusRequest(TaskStatus.DONE)));
        assertNotMember(() -> workspaceService.deleteTask(p, taskId, outsider));
    }

    @Test @DisplayName("팀원 누구나 제목·담당자·마감일을 고치고, 상태는 그대로, null을 보내면 담당자·마감일이 비워진다")
    void editTask() {
        Long taskId = workspaceService.addTask(p, leader,
                new TaskCreateRequest("ERD", leader, LocalDate.now(clock).plusDays(1))).id();
        long version = workspaceService.changeTaskStatus(p, taskId, leader, new TaskStatusRequest(TaskStatus.IN_PROGRESS))
                .version();   // 화면이 받은 version (상태를 바꿔서 1 올라감)
        LocalDate later = LocalDate.now(clock).plusDays(5);

        workspaceService.editTask(p, taskId, member, new TaskUpdateRequest("  ERD 다시  ", member, later, version));
        em.flush();
        em.clear();

        TaskResponse edited = workspaceService.getWorkspace(p, leader).tasks().get(0);
        assertThat(edited.title()).isEqualTo("ERD 다시");
        assertThat(edited.assigneeId()).isEqualTo(member);
        assertThat(edited.dueDate()).isEqualTo(later);
        assertThat(edited.status()).isEqualTo(TaskStatus.IN_PROGRESS);   // 고쳐도 상태는 그대로

        workspaceService.editTask(p, taskId, member, new TaskUpdateRequest("ERD 다시", null, null, edited.version()));
        em.flush();
        em.clear();

        TaskResponse cleared = workspaceService.getWorkspace(p, leader).tasks().get(0);
        assertThat(cleared.assigneeId()).isNull();
        assertThat(cleared.dueDate()).isNull();
    }

    @Test @DisplayName("고칠 때도 담당자는 팀원만(400 COLLAB_011), 다른 팀 할 일은 404 COLLAB_010, 외부인은 403 COLLAB_001")
    void editRules() {
        Long taskId = workspaceService.addTask(p, leader, new TaskCreateRequest("ERD", null, null)).id();
        Long otherTaskId = workspaceService.addTask(other, outsider, new TaskCreateRequest("남의 할 일", null, null)).id();

        assertThatThrownBy(() -> workspaceService.editTask(p, taskId, leader, new TaskUpdateRequest("ERD", outsider, null, 0L)))
                .isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.INVALID_ASSIGNEE);
        assertThatThrownBy(() -> workspaceService.editTask(p, otherTaskId, leader, new TaskUpdateRequest("내 것", null, null, 0L)))
                .isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.TASK_NOT_FOUND);
        assertNotMember(() -> workspaceService.editTask(p, taskId, outsider, new TaskUpdateRequest("몰래", null, null, 0L)));
    }

    @Test @DisplayName("팀마다 100개까지, 101번째는 409 COLLAB_012")
    void maxTasks() {
        for (int i = 1; i <= WorkspaceService.MAX_TASKS; i++) {
            workspaceService.addTask(p, leader, new TaskCreateRequest("할 일 " + i, null, null));
        }

        assertThatThrownBy(() -> workspaceService.addTask(p, leader, new TaskCreateRequest("하나 더", null, null)))
                .isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.TOO_MANY_TASKS);
    }

    // ---------- 도우미 (WorkspaceServiceTest와 같음) ----------

    static void assertNotMember(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.NOT_TEAM_MEMBER);
    }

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