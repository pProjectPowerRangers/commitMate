package com.commitmate.backend.project;

import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.global.config.PasswordConfig;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.skill.SkillDataInitializer;
import com.commitmate.backend.skill.SkillRepository;
import com.commitmate.backend.team.TeamRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 프로젝트 시드(B-5). 테스트 컨텍스트가 뜰 때 기술 시드 → 프로젝트 시드가 차례로 이미 한 번 돈다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TimeConfig.class, PasswordConfig.class, TeamService.class,
        SkillDataInitializer.class, ProjectDataInitializer.class})
@DisplayName("프로젝트 시드 (B-5)")
class ProjectDataInitializerTest {

    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired UserRepository userRepository;
    @Autowired SkillRepository skillRepository;
    @Autowired ProjectDataInitializer initializer;
    @Autowired Clock clock;

    @Test
    @DisplayName("프로젝트 10개가 모두 팀과 함께 들어가고, 마감일은 오늘 이후다")
    void seedsTenProjects() {
        List<Project> projects = projectRepository.findAll();

        assertThat(projects).hasSize(10);
        assertThat(projects).allSatisfy(p -> {
            assertThat(teamRepository.findByProjectId(p.getId())).isPresent();
            assertThat(p.getDeadline()).isAfterOrEqualTo(LocalDate.now(clock));
        });
        assertThat(projects.stream().flatMap(p -> p.getFields().stream()).distinct()).hasSizeGreaterThanOrEqualTo(6);
    }

    @Test
    @DisplayName("일부 프로젝트는 팀원이 있고, 정원이 다 찬 프로젝트는 모집 마감이다")
    void someTeamsHaveMembers() {
        List<Project> projects = projectRepository.findAll();

        long withMembers = projects.stream()
                .filter(p -> teamRepository.findByProjectId(p.getId()).orElseThrow().getMembers().size() > 1)
                .count();
        assertThat(withMembers).isEqualTo(5);
        assertThat(projects).filteredOn(p -> p.getStatus() == ProjectStatus.CLOSED)
                .singleElement()
                .satisfies(p -> assertThat(p.isAllRolesFull()).isTrue());
    }

    @Test
    @DisplayName("1번 팀장은 예시표와 같은 Java 3·Spring Boot 3")
    void exampleTeamLeader() {
        User leader = userRepository.findByEmail("leader01" + ProjectDataInitializer.EMAIL_DOMAIN).orElseThrow();
        Map<String, Integer> levels = leader.getSkills().stream()
                .collect(Collectors.toMap(s -> s.getSkill().getName(), s -> s.getLevel()));

        assertThat(levels).containsExactlyInAnyOrderEntriesOf(Map.of("Java", 3, "Spring Boot", 3));
        assertThat(projectRepository.findAll()).anySatisfy(p -> assertThat(p.getLeaderId()).isEqualTo(leader.getId()));
    }

    @Test
    @DisplayName("다시 실행해도 중복으로 들어가지 않는다")
    void runTwice() {
        initializer.run(null);

        assertThat(projectRepository.count()).isEqualTo(10);
        assertThat(userRepository.count()).isEqualTo(17);
    }
}
