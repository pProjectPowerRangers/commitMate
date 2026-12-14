package com.commitmate.backend.user;

import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.global.config.PasswordConfig;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.project.ProjectDataInitializer;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillDataInitializer;
import com.commitmate.backend.skill.SkillRepository;
import com.commitmate.backend.team.TeamService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.commitmate.backend.skill.SkillCategory.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 사용자 시드(A-5). 테스트 DB가 뜰 때 기술 시드 → 프로젝트 시드(#84) → 사용자 시드가 차례로 한 번 돈다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TimeConfig.class, PasswordConfig.class, TeamService.class,
        SkillDataInitializer.class, ProjectDataInitializer.class, UserDataInitializer.class})
@DisplayName("사용자 시드 (A-5)")
class UserDataInitializerTest {

    @Autowired
    UserRepository userRepository;
    @Autowired
    UserDataInitializer initializer;
    @Autowired
    PasswordEncoder passwordEncoder;
    @Autowired
    SkillRepository skillRepository;

    @Test
    @DisplayName("시연 계정 4개 + 지원자 30명 모두 프로필이 완성돼 있고 입력 규칙을 지킨다")
    void allProfilesComplete() {
        List<User> users = seededUsers();

        assertThat(users).hasSize(34);
        assertThat(users).allSatisfy(user -> {
            assertThat(user.isProfileComplete()).isTrue();
            assertThat(user.getWeeklyHours()).isBetween(1, 40);
            assertThat(user.getGrade()).isBetween(1, 6);
            assertThat(user.getInterests()).isNotEmpty();
        });
    }

    @Test
    @DisplayName("지원자 30명의 희망 역할 분포")
    void roleDistribution() {
        Map<SkillCategory, Long> countByRole = seededUsers().stream()
                .filter(user -> user.getEmail().startsWith("user"))
                .collect(Collectors.groupingBy(User::getPreferredRole, Collectors.counting()));

        assertThat(countByRole).containsExactlyInAnyOrderEntriesOf(Map.of(
                BACKEND, 9L, FRONTEND, 9L, DEVOPS, 3L, AI_DATA, 4L, UI_UX, 3L, PLANNING, 2L));
    }

    @Test
    @DisplayName("시연 계정의 기술은 계산 규칙 예시표(scoring-rules.md 3장)와 같다")
    void demoAccountsMatchScoringExample() {
        assertThat(levelsOf("demo-leader")).containsExactlyInAnyOrderEntriesOf(Map.of("Java", 3, "Spring Boot", 3));
        assertThat(levelsOf("demo-a")).containsExactlyInAnyOrderEntriesOf(Map.of("React", 3, "Java", 1, "Docker", 2));
        assertThat(levelsOf("demo-b")).containsExactlyInAnyOrderEntriesOf(Map.of("Java", 4, "Spring Boot", 4, "Docker", 1));
        assertThat(levelsOf("demo-c")).containsExactlyInAnyOrderEntriesOf(Map.of("React", 1));
    }

    @Test
    @DisplayName("비밀번호는 BCrypt로 암호화돼 저장되고, 시드 비밀번호로 로그인할 수 있다")
    void passwordIsEncoded() {
        User demo = userRepository.findByEmail("demo-a" + UserDataInitializer.EMAIL_DOMAIN).orElseThrow();

        assertThat(demo.getPassword()).isNotEqualTo("seed1234!");
        assertThat(passwordEncoder.matches("seed1234!", demo.getPassword())).isTrue();
    }

    @Test
    @DisplayName("다시 실행해도 중복으로 들어가지 않는다 (#84 17명 + A-5 34명)")
    void runTwice() {
        initializer.run(null);

        assertThat(userRepository.count()).isEqualTo(17 + 34);
    }

    /**
     * 서버 .env에 SEED_PASSWORD가 없으면 compose가 빈 문자열("")을 넘긴다. 이때 기본값(seed1234!)은 쓰이지 않는다.
     * 빈 비밀번호로 만들면 로그인할 수 없는 계정이 생기고, 다음 시작부터는 건너뛰어서 영원히 고쳐지지 않는다 (#99 서연 리뷰)
     */
    @Test
    @DisplayName("시드 비밀번호가 비어 있으면 아무것도 넣지 않고 서버 시작을 막는다")
    void blankSeedPasswordFails() {
        UserRepository emptyUserRepository = mock(UserRepository.class); // existsByEmail이 false → 아직 시드가 없는 서버
        UserDataInitializer initializer = new UserDataInitializer(emptyUserRepository, skillRepository, passwordEncoder, "");

        assertThatThrownBy(() -> initializer.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SEED_PASSWORD");
        verify(emptyUserRepository, never()).save(any()); // 한 명도 저장하지 않았다
    }

    /**
     * A-5 시드만 고른다 (#84의 leader·member 제외)
     */
    private List<User> seededUsers() {
        return userRepository.findAll().stream()
                .filter(user -> user.getEmail().startsWith("demo-") || user.getEmail().startsWith("user"))
                .toList();
    }

    /**
     * 기술 이름 → 레벨
     */
    private Map<String, Integer> levelsOf(String id) {
        User user = userRepository.findByEmail(id + UserDataInitializer.EMAIL_DOMAIN).orElseThrow();
        return user.getSkills().stream()
                .collect(Collectors.toMap(skill -> skill.getSkill().getName(), UserSkill::getLevel));
    }
}