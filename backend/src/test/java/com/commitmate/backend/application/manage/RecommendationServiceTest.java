package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.ApplyErrorCode;
import com.commitmate.backend.application.ApplyException;
import com.commitmate.backend.application.manage.dto.MyMatchResponse;
import com.commitmate.backend.application.manage.dto.RecommendedProjectsResponse;
import com.commitmate.backend.application.manage.dto.RecommendedProjectsResponse.Item;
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
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.team.TeamRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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
import java.util.Objects;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 홈 추천 (C-11 최소안). 나 = C-4·C-9 테스트의 지원자 B와 같은 기술 (React 3, Java 1, Docker 2, Kotlin 2, 주 6시간, 주말).
 *
 * <ul>
 *   <li>"React 빈자리": 팀장(Java 3, Spring Boot 3), 요구 Java·Spring Boot·React 필수 + Docker 우대 → 나는 매칭 47, 기여도 100</li>
 *   <li>"백엔드 꽉 참": 요구 Java·Spring Boot만 → 팀장이 이미 100 → 기여도 null (맨 뒤)</li>
 *   <li>빠져야 하는 것: 내가 팀장인 프로젝트, 내가 이미 팀원인 프로젝트, 마감된 프로젝트</li>
 * </ul>
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")   // 쿼리 수 측정용
@Import({JpaAuditingConfig.class, TimeConfig.class, MatchingConfig.class, MatchingService.class,
        ProjectService.class, SkillService.class, TeamService.class, ProjectSnapshotLoader.class, MyMatchService.class,
        RecommendationService.class})
@DisplayName("홈 나에게 맞는 프로젝트 (C-11)")
class RecommendationServiceTest {

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired TeamService teamService;
    @Autowired RecommendationService recommendationService;
    @Autowired MyMatchService myMatchService;
    @Autowired Clock clock;

    Skill java, spring, react, docker, kotlin;
    Long me, leader;

    @BeforeEach
    void setUp() {
        java = skill("Java", SkillCategory.BACKEND);
        spring = skill("Spring Boot", SkillCategory.BACKEND);
        react = skill("React", SkillCategory.FRONTEND);
        docker = skill("Docker", SkillCategory.DEVOPS);
        kotlin = skill("Kotlin", SkillCategory.BACKEND);
        leader = user("leader@test.com", 10, java, 3, spring, 3);
        me = user("me@test.com", 6, react, 3, java, 1, docker, 2, kotlin, 2);
    }

    @Test @DisplayName("기여도 순, 팀이 이미 다 채운 프로젝트(기여도 null)는 맨 뒤, 숫자는 C-9 미리보기와 같다")
    void orderAndSameNumbersAsPreview() {
        Long full = project("백엔드 꽉 참", leader, false);
        Long reactGap = project("React 빈자리", leader, true);
        flushAndClear();

        RecommendedProjectsResponse res = recommendationService.recommend(me);

        assertThat(res.hasSkills()).isTrue();
        assertThat(res.projects()).extracting(i -> i.project().id()).containsExactly(reactGap, full);
        Item first = res.projects().getFirst();
        MyMatchResponse preview = myMatchService.myMatch(me, reactGap);
        assertThat(first.matchScore()).isEqualTo(47).isEqualTo(preview.matchScore());
        assertThat(first.contribution()).isEqualTo(100).isEqualTo(preview.contribution());
        assertThat(first.reason()).isEqualTo(preview.reasons().getFirst());
        assertThat(res.projects().get(1).contribution()).isNull();
    }

    @Test @DisplayName("내가 팀장·팀원인 프로젝트와 마감된 프로젝트는 빠진다")
    void excludesMineMemberAndClosed() {
        Long open = project("React 빈자리", leader, true);
        Long mine = project("내 프로젝트", me, true);
        Long joined = project("이미 합류", leader, true);
        teamService.addMember(joined, me, SkillCategory.FRONTEND, LocalDateTime.now(clock));
        Long closed = project("마감됨", leader, true);
        projectRepository.findById(closed).orElseThrow().close();
        flushAndClear();

        RecommendedProjectsResponse res = recommendationService.recommend(me);

        assertThat(res.projects()).extracting(i -> i.project().id()).containsExactly(open)
                .doesNotContain(mine, joined, closed);
    }

    @Test @DisplayName("후보가 7개여도 5개만, 기여도는 높은 순(같으면 매칭 점수 높은 순)")
    void topFive() {
        for (int i = 0; i < 4; i++) project("React 빈자리 " + i, leader, true);
        for (int i = 0; i < 3; i++) project("백엔드 꽉 참 " + i, leader, false);
        flushAndClear();

        List<Item> items = recommendationService.recommend(me).projects();

        assertThat(items).hasSize(5);
        assertThat(items.subList(0, 4)).allMatch(i -> Objects.equals(i.contribution(), 100));
        assertThat(items.get(4).contribution()).isNull();
    }

    @Test @DisplayName("기술이 없으면 hasSkills=false (기여도는 전부 0이라 매칭 점수 순)")
    void noSkills() {
        Long nobody = user("n@test.com", 10);
        project("React 빈자리", leader, true);
        flushAndClear();

        RecommendedProjectsResponse res = recommendationService.recommend(nobody);

        assertThat(res.hasSkills()).isFalse();
        assertThat(res.projects()).allMatch(i -> i.contribution() == null || i.contribution() == 0);
    }

    @Test @DisplayName("토큰의 회원이 DB에 없으면 404 APPLY_013")
    void userNotFound() {
        assertThatThrownBy(() -> recommendationService.recommend(999_999L))
                .isInstanceOfSatisfying(ApplyException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ApplyErrorCode.APPLICANT_NOT_FOUND));
    }

    @Test @DisplayName("측정: 후보 수에 따른 쿼리 수 (최소안은 프로젝트마다 스냅샷을 따로 읽어 후보 수에 비례)")
    void measureQueries() {
        long[] counts = new long[3];
        int[] sizes = {1, 10, 30};
        int made = 0;
        for (int k = 0; k < sizes.length; k++) {
            for (; made < sizes[k]; made++) project("후보 " + made, leader, true);
            flushAndClear();
            Statistics stats = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
            stats.clear();
            long start = System.nanoTime();
            int returned = recommendationService.recommend(me).projects().size();
            long micros = (System.nanoTime() - start) / 1_000;
            counts[k] = stats.getPrepareStatementCount();
            System.out.printf("[C-11] 후보 %2d개: 쿼리 %3d개, %d ms (결과 %d개)%n", sizes[k], counts[k], micros / 1000, returned);
            em.clear();
        }
        assertThat(counts[2]).isGreaterThan(counts[0]);     // 최소안의 알려진 한계: 후보가 늘면 쿼리도 는다 (문서에 기록)
    }

    // ───────────── 준비 도우미 ─────────────

    Skill skill(String name, SkillCategory category) {
        Skill s = new Skill(name, category);
        em.persist(s);
        return s;
    }

    Long user(String email, int weeklyHours, Object... skillLevels) {
        User u = new User(email, "encoded-password", email);
        u.updateProfile(null, null, null, null, null, weeklyHours, Set.of(TimeSlot.WEEKEND), Set.of());
        for (int i = 0; i < skillLevels.length; i += 2) {
            u.addSkill((Skill) skillLevels[i], (Integer) skillLevels[i + 1]);
        }
        em.persist(u);
        return u.getId();
    }

    /**
     * @param needsReact true면 요구 Java·Spring Boot·React 필수 + Docker 우대 (팀장만으론 커버리지 60),
     *                   false면 Java·Spring Boot 필수만 (팀장이 이미 100)
     */
    Long project(String title, Long leaderId, boolean needsReact) {
        LocalDate deadline = LocalDate.now(clock).plusDays(7);
        Project project = Project.builder()
                .leaderId(leaderId)
                .title(title)
                .description("추천 테스트")
                .fields(Set.of(ProjectField.WEB))
                .deadline(deadline)
                .startDate(deadline.plusDays(1))
                .endDate(deadline.plusDays(30))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(SkillCategory.BACKEND, 2);
        project.addRole(SkillCategory.FRONTEND, 2);
        project.addSkill(java, true, 2);
        project.addSkill(spring, true, 2);
        if (needsReact) {
            project.addSkill(react, true, 2);
            project.addSkill(docker, false, 2);
        }
        project.assignLeaderRole(SkillCategory.BACKEND);
        projectRepository.save(project);
        teamRepository.save(Team.createWithLeader(project, leaderId, SkillCategory.BACKEND, LocalDateTime.now(clock)));
        return project.getId();
    }

    void flushAndClear() {
        em.flush();
        em.clear();
    }
}
