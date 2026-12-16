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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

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
    @Autowired TeamService teamService;
    @Autowired PasswordEncoder passwordEncoder;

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

    @Test
    @DisplayName("팀장·팀원 17명 모두 프로필이 완성돼 있고, 주당 시간·시간대가 자기 프로젝트와 같다 (B-14)")
    void allSeedUsersHaveCompleteProfile() {
        List<User> users = userRepository.findAll();

        assertThat(users).hasSize(17);
        assertThat(users).allSatisfy(user -> {
            assertThat(user.isProfileComplete()).isTrue();
            assertThat(user.getPreferredRole()).isNotNull();
            assertThat(user.getInterests()).isNotEmpty();
        });

        User leader1 = userRepository.findByEmail("leader01" + ProjectDataInitializer.EMAIL_DOMAIN).orElseThrow();
        Project p1 = projectRepository.findAll().stream()
                .filter(p -> p.getLeaderId().equals(leader1.getId()))
                .findFirst().orElseThrow();
        assertThat(leader1.getWeeklyHours()).isEqualTo(p1.getWeeklyHours());
        assertThat(leader1.getTimeSlots()).containsExactlyInAnyOrderElementsOf(p1.getTimeSlots());
    }

    /**
     * 서버 .env에 SEED_PASSWORD가 없으면 compose가 빈 문자열("")을 넘긴다 → 로그인할 수 없는 계정이 생기고,
     * 다음 시작부터는 건너뛰어서 고쳐지지 않는다 (#99 리뷰). UserDataInitializer와 같은 검사.
     */
    @Test
    @DisplayName("시드 비밀번호가 비어 있으면 아무것도 넣지 않고 서버 시작을 막는다 (B-14)")
    void blankSeedPasswordFails() {
        UserRepository emptyUserRepository = mock(UserRepository.class); // existsByEmail이 false → 아직 시드가 없는 서버
        ProjectDataInitializer blank = new ProjectDataInitializer(
                projectRepository, skillRepository, emptyUserRepository, teamService, passwordEncoder, clock);
        ReflectionTestUtils.setField(blank, "seedPassword", ""); // @Value 필드 주입이라 직접 넣는다

        assertThatThrownBy(() -> blank.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SEED_PASSWORD");
        verify(emptyUserRepository, never()).save(any()); // 한 명도 저장하지 않았다
    }
}
