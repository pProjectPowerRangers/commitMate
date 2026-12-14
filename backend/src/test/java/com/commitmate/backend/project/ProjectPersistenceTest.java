package com.commitmate.backend.project;

import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.dto.ProjectCreateRequest;
import com.commitmate.backend.project.dto.ProjectCreateRequest.RoleRequest;
import com.commitmate.backend.project.dto.ProjectCreateRequest.SkillRequest;
import com.commitmate.backend.project.dto.ProjectDetailResponse;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.team.TeamMember;
import com.commitmate.backend.team.TeamRepository;
import com.commitmate.backend.team.TeamService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 저장 테스트 (이슈 #13 완료 기준: cascade 저장 테스트, 등록하면 Team이 생기고 작성자가 팀장).
 *
 * <p>@DataJpaTest는 테스트용 내장 DB(H2)를 띄운다. 각 테스트는 끝나면 롤백된다.
 * flush()로 INSERT를 DB에 보내고 clear()로 1차 캐시를 비운 뒤 다시 읽어야 "진짜 DB에 저장됐는지" 확인된다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TimeConfig.class, ProjectService.class, SkillService.class, TeamService.class})
class ProjectPersistenceTest {

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired ProjectService projectService;

    private static final LocalDate DEADLINE = LocalDate.now().plusDays(7);

    Skill java, spring;

    @BeforeEach
    void setUp() {
        java = new Skill("Java", SkillCategory.BACKEND);
        spring = new Skill("Spring Boot", SkillCategory.BACKEND);
        em.persist(java);    // project_skill이 FK로 가리키므로 먼저 저장
        em.persist(spring);
    }

    @Test
    @DisplayName("프로젝트만 save해도 요구 기술·모집 역할·분야·시간대가 함께 저장된다 (cascade)")
    void cascadeSave() {
        Project project = Project.builder()
                .leaderId(1L)
                .title("CommitMate")
                .description("팀 빌딩 서비스")
                .fields(Set.of(ProjectField.WEB, ProjectField.AI))
                .deadline(DEADLINE)
                .startDate(DEADLINE.plusDays(3))
                .endDate(DEADLINE.plusDays(40))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKDAY_EVENING, TimeSlot.WEEKEND))
                .build();
        project.addRole(SkillCategory.BACKEND, 2);
        project.addRole(SkillCategory.FRONTEND, 1);
        project.addSkill(java, true, 2);
        project.addSkill(spring, false, 3);

        projectRepository.save(project); // 자식은 save하지 않는다
        em.flush();
        em.clear();

        Project found = projectRepository.findById(project.getId()).orElseThrow();
        assertThat(found.getRoles()).extracting(ProjectRole::getRole, ProjectRole::getCapacity)
                .containsExactlyInAnyOrder(tuple(SkillCategory.BACKEND, 2), tuple(SkillCategory.FRONTEND, 1));
        assertThat(found.getSkills()).extracting(ProjectSkill::getSkillId, ProjectSkill::isRequired)
                .containsExactlyInAnyOrder(tuple(java.getId(), true), tuple(spring.getId(), false));
        assertThat(found.getFields()).containsExactlyInAnyOrder(ProjectField.WEB, ProjectField.AI);
        assertThat(found.getTimeSlots()).containsExactlyInAnyOrder(TimeSlot.WEEKDAY_EVENING, TimeSlot.WEEKEND);
        assertThat(found.getCreatedAt()).isNotNull(); // BaseEntity auditing
    }

    @Test
    @DisplayName("등록하면 Team이 생기고 작성자가 팀장으로 등록되며, 팀장 역할 1자리가 채워진다")
    void createMakesTeamWithLeader() {
        Long leaderId = 7L;
        ProjectCreateRequest request = new ProjectCreateRequest(
                "CommitMate", "팀 빌딩 서비스",
                Set.of(ProjectField.WEB),
                DEADLINE, DEADLINE.plusDays(3), DEADLINE.plusDays(40),
                10, Set.of(TimeSlot.WEEKEND),
                SkillCategory.BACKEND,
                List.of(new RoleRequest(SkillCategory.BACKEND, 2), new RoleRequest(SkillCategory.FRONTEND, 1)),
                List.of(new SkillRequest(java.getId(), true, null)));

        Long projectId = projectService.create(leaderId, request);
        em.flush();
        em.clear();

        Team team = teamRepository.findByProjectId(projectId).orElseThrow();
        assertThat(team.getMembers()).singleElement()
                .extracting(TeamMember::getUserId, TeamMember::getRole, TeamMember::isLeader)
                .containsExactly(leaderId, SkillCategory.BACKEND, true);

        ProjectDetailResponse detail = projectService.getDetail(projectId);
        assertThat(detail.roles())
                .extracting(ProjectDetailResponse.RoleResponse::role, ProjectDetailResponse.RoleResponse::filled)
                .containsExactly(tuple(SkillCategory.BACKEND, 1), tuple(SkillCategory.FRONTEND, 0));
        assertThat(detail.skills().getFirst().requiredLevel()).isEqualTo(2); // 안 보내면 기본값 2
        assertThat(detail.skills().getFirst().name()).isEqualTo("Java");
        assertThat(detail.members()).hasSize(1);
    }

    @Test
    @DisplayName("요구 기술에 없는 기술 번호가 있으면 400 PROJECT_017, 프로젝트가 저장되지 않는다")
    void createWithUnknownSkill() {
        ProjectCreateRequest request = new ProjectCreateRequest(
                "CommitMate", "팀 빌딩 서비스",
                Set.of(ProjectField.WEB),
                DEADLINE, DEADLINE.plusDays(3), DEADLINE.plusDays(40),
                10, Set.of(TimeSlot.WEEKEND),
                SkillCategory.BACKEND,
                List.of(new RoleRequest(SkillCategory.BACKEND, 2)),
                List.of(new SkillRequest(java.getId(), true, null), new SkillRequest(999_999L, false, null)));

        assertThatThrownBy(() -> projectService.create(7L, request))
                .extracting("errorCode").isEqualTo(ProjectErrorCode.SKILL_NOT_FOUND);
        assertThat(projectRepository.count()).isZero();
    }
}
