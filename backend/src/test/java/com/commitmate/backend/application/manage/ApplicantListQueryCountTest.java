package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.Application;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.MatchingConfig;
import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.team.TeamRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * C-7 지원자 목록 N+1 측정. 지원자 수(1·10·50명)를 늘려 가며 GET /api/projects/{id}/applicants 한 번에
 * 나가는 쿼리 수와 평균 응답 시간을 잰다. 결과는 docs/troubleshooting/applicant-n-plus-one.md 에 기록.
 *
 * <p>지원자 한 명 = 기술 3개 + 시간대 2개 + 관심 분야 2개 (화면에 보이는 컬렉션 3종을 모두 채움).
 * 측정 → 출력을 먼저 다 하고 검사는 마지막에 한다. 그래야 "개선 전" 설정으로 돌려도 숫자가 로그에 남는다.
 *
 * <p>기본은 H2. MySQL로 재려면 환경 변수 SPRING_TEST_DATABASE_REPLACE=none + SPRING_DATASOURCE_* 를 주고 실행.
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")   // 쿼리 수 세기용
@Import({JpaAuditingConfig.class, TimeConfig.class, MatchingConfig.class, MatchingService.class,
        ProjectService.class, TeamService.class,
        ProjectSnapshotLoader.class, ApplicantQueryService.class, BalanceService.class})
@DisplayName("C-7 지원자 목록 N+1 측정")
class ApplicantListQueryCountTest {

    static final int[] APPLICANT_COUNTS = {1, 10, 50};
    static final int WARMUP = 10;     // 측정 전 미리 호출하는 횟수
    static final int ROUNDS = 30;     // 평균 낼 횟수

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired ApplicantQueryService queryService;
    @Autowired Clock clock;

    Skill java, spring, react, docker;
    Long leader;

    @Test
    @DisplayName("지원자 수가 1명 → 10명 → 50명으로 늘어도 목록 조회 쿼리 수는 같다")
    void queryCountDoesNotGrowWithApplicants() {
        java = skill("Java", SkillCategory.BACKEND);
        spring = skill("Spring Boot", SkillCategory.BACKEND);
        react = skill("React", SkillCategory.FRONTEND);
        docker = skill("Docker", SkillCategory.DEVOPS);
        leader = user("leader@c7.test", "팀장", java, 3, spring, 3);

        Map<Integer, Long> projects = new LinkedHashMap<>();
        for (int n : APPLICANT_COUNTS) {
            projects.put(n, projectWithApplicants(n));   // 프로젝트마다 지원자 n명 (서로 안 섞임)
        }
        projects.values().forEach(id -> warmUp(() -> queryService.list(leader, id, null, null)));   // 먼저 잰 쪽만 느려지지 않게 전부 데운 뒤 잰다

        Map<Integer, Long> queries = new LinkedHashMap<>();
        Map<Integer, Double> millis = new LinkedHashMap<>();
        projects.forEach((n, id) -> {
            queries.put(n, countQueries(() -> queryService.list(leader, id, null, null)));
            millis.put(n, averageMillis(() -> queryService.list(leader, id, null, null)));
        });

        queries.forEach((n, q) -> System.out.printf("[C-7] 지원자 %3d명: 쿼리 %3d개, 평균 %.2f ms%n", n, q, millis.get(n)));

        assertThat(queries.values()).as("지원자 수에 따른 쿼리 수 %s", queries).containsOnly(queries.get(1));
    }

    // ───────────── 측정 도우미 ─────────────

    /** 1차 캐시를 비우고 한 번 호출했을 때 DB로 간 쿼리(PreparedStatement) 수 */
    long countQueries(Runnable call) {
        Statistics stats = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        em.clear();
        stats.clear();
        call.run();
        return stats.getPrepareStatementCount();
    }

    /** JIT·커넥션이 데워지기 전 값은 버리려고 몇 번 미리 호출 */
    void warmUp(Runnable call) {
        for (int i = 0; i < WARMUP; i++) {
            em.clear();
            call.run();
        }
    }

    /** ROUNDS번 평균(ms). 매번 1차 캐시를 비워서 매번 DB에서 다시 읽게 한다 */
    double averageMillis(Runnable call) {
        long total = 0;
        for (int i = 0; i < ROUNDS; i++) {
            em.clear();
            long start = System.nanoTime();
            call.run();
            total += System.nanoTime() - start;
        }
        return total / 1_000_000.0 / ROUNDS;
    }

    // ───────────── 데이터 준비 ─────────────

    Long projectWithApplicants(int n) {
        LocalDate deadline = LocalDate.now(clock).plusDays(7);
        Project project = Project.builder()
                .leaderId(leader)
                .title("C-7 측정 " + n)
                .description("N+1 측정용")
                .fields(Set.of(ProjectField.WEB))
                .deadline(deadline)
                .startDate(deadline.plusDays(1))
                .endDate(deadline.plusDays(30))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(SkillCategory.BACKEND, 2);
        project.addRole(SkillCategory.FRONTEND, 60);
        project.addSkill(java.getId(), true, 2);
        project.addSkill(spring.getId(), true, 2);
        project.addSkill(react.getId(), true, 2);
        project.addSkill(docker.getId(), false, 2);
        project.assignLeaderRole(SkillCategory.BACKEND);
        projectRepository.save(project);
        teamRepository.save(Team.createWithLeader(project, leader, SkillCategory.BACKEND, LocalDateTime.now(clock)));

        LocalDateTime t0 = LocalDateTime.now(clock).withNano(0);
        List<Long> applicants = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            applicants.add(user("p" + n + "-u" + i + "@c7.test", "지원자" + i, react, 1 + i % 4, java, 1 + (i + 1) % 4, docker, 2));
        }
        for (int i = 0; i < n; i++) {
            Application app = Application.submit(project, project.findRole(SkillCategory.FRONTEND).orElseThrow(),
                    applicants.get(i), "같이 하고 싶어요", t0.plusMinutes(i));
            em.persist(app);
        }
        em.flush();
        em.clear();
        return project.getId();
    }

    Skill skill(String name, SkillCategory category) {
        Skill s = new Skill(name, category);
        em.persist(s);
        return s;
    }

    /** (기술, 레벨) 쌍 + 시간대 2개 + 관심 분야 2개를 가진 사용자 */
    Long user(String email, String name, Object... skillLevels) {
        User u = new User(email, "encoded-password", name);
        ReflectionTestUtils.setField(u, "weeklyHours", 10);
        ReflectionTestUtils.setField(u, "timeSlots", new HashSet<>(Set.of(TimeSlot.WEEKEND, TimeSlot.WEEKDAY_EVENING)));
        ReflectionTestUtils.setField(u, "interests", new HashSet<>(Set.of(ProjectField.WEB, ProjectField.AI)));
        for (int i = 0; i < skillLevels.length; i += 2) {
            u.addSkill((Skill) skillLevels[i], (Integer) skillLevels[i + 1]);
        }
        em.persist(u);
        return u.getId();
    }
}
