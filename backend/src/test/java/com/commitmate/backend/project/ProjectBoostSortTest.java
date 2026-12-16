package com.commitmate.backend.project;

import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.PageResponse;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.dto.ProjectSearchCondition;
import com.commitmate.backend.project.dto.ProjectSummaryResponse;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.TeamService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 프로젝트 목록 부스트 정렬 테스트 (이슈 #35 B-9, PRD 07장).
 *
 * <ul>
 *   <li>boostedUntil이 지금보다 뒤이고 모집 중인 공고 중 결제가 먼저 끝난 순서로 최대 3개만 맨 위에 고정</li>
 *   <li>3개를 넘는 노출 중 공고와 나머지 공고는 최신순</li>
 *   <li>고정된 공고에만 boosted = true ("상단 노출" 배지)</li>
 * </ul>
 * "지금"은 2026-12-14 12:00(서울)로 고정한다. 결제 시각은 extendBoost(결제 시각, 7)로 넣는다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, ProjectService.class, SkillService.class, TeamService.class,
        ProjectBoostSortTest.FixedClock.class})
@DisplayName("프로젝트 목록: 부스트 정렬 (B-9)")
class ProjectBoostSortTest {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 12, 0);
    static final int BOOST_DAYS = 7;

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW.atZone(TimeConfig.SEOUL).toInstant(), TimeConfig.SEOUL);
        }
    }

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectService projectService;

    private static final Pageable FIRST_PAGE = PageRequest.of(0, 20);
    private long spring;

    @BeforeEach
    void saveSkill() {
        Skill skill = new Skill("Spring Boot", SkillCategory.BACKEND);
        em.persist(skill);
        spring = skill.getId();
    }

    @Test
    @DisplayName("부스트 중인 공고가 최신 공고보다 먼저 나오고, 그 안은 결제가 먼저 끝난 순서다")
    void boostedFirst_byPaymentOrder() {
        Project old = save("오래된 공고");
        Project paidLater = save("나중에 결제");
        Project paidFirst = save("먼저 결제");
        Project newest = save("최신 공고");
        boost(paidLater, NOW.minusHours(1));
        boost(paidFirst, NOW.minusHours(2));
        flushAndClear();

        assertThat(ids(search())).containsExactly(
                paidFirst.getId(), paidLater.getId(), newest.getId(), old.getId());
    }

    @Test
    @DisplayName("노출 중인 공고가 4개면 결제가 먼저 끝난 3개만 고정하고, 4번째는 최신순 자리로 간다")
    void pinnedUpToThree() {
        Project p1 = save("1번 결제");
        Project p2 = save("2번 결제");
        Project p3 = save("3번 결제");
        Project normal = save("일반 공고");
        Project p4 = save("4번 결제 (가장 최신 등록)");
        boost(p1, NOW.minusHours(4));
        boost(p2, NOW.minusHours(3));
        boost(p3, NOW.minusHours(2));
        boost(p4, NOW.minusHours(1));
        flushAndClear();

        PageResponse<ProjectSummaryResponse> page = search();

        assertThat(ids(page)).containsExactly(
                p1.getId(), p2.getId(), p3.getId(), // 고정 3개
                p4.getId(), normal.getId());        // 나머지는 최신순
        assertThat(page.content()).extracting(ProjectSummaryResponse::boosted)
                .containsExactly(true, true, true, false, false); // 배지도 고정 3개에만
    }

    @Test
    @DisplayName("부스트가 끝난 공고는 일반 공고처럼 최신순으로 나오고 배지가 없다")
    void expiredBoost_isNormal() {
        Project expired = save("부스트 끝남");
        Project newest = save("최신 공고");
        boost(expired, NOW.minusDays(BOOST_DAYS)); // boostedUntil = NOW → 지금보다 뒤가 아니므로 끝남
        flushAndClear();

        PageResponse<ProjectSummaryResponse> page = search();

        assertThat(ids(page)).containsExactly(newest.getId(), expired.getId());
        assertThat(page.content()).extracting(ProjectSummaryResponse::boosted).containsOnly(false);
    }

    @Test
    @DisplayName("마감된 공고는 boostedUntil이 남아 있어도 고정하지 않는다 (#103 합의)")
    void closedProject_notPinned() {
        Project closed = save("부스트 후 마감");
        Project newest = save("최신 공고");
        boost(closed, NOW.minusHours(1));
        closed.close();
        flushAndClear();

        PageResponse<ProjectSummaryResponse> page = search();

        assertThat(ids(page)).containsExactly(newest.getId(), closed.getId());
        assertThat(page.content()).extracting(ProjectSummaryResponse::boosted).containsOnly(false);
    }

    @Test
    @DisplayName("부스트 중에 연장 결제를 해도 처음 결제 시각 기준 순서가 유지된다")
    void extendKeepsOrder() {
        Project first = save("먼저 결제 후 연장");
        Project second = save("나중에 결제");
        boost(first, NOW.minusHours(3));
        boost(second, NOW.minusHours(2));
        boost(first, NOW.minusHours(1)); // 연장: boostedUntil은 늘지만 고정 순서는 그대로
        flushAndClear();

        assertThat(ids(search())).containsExactly(first.getId(), second.getId());
        assertThat(projectRepository.findById(first.getId()).orElseThrow().getBoostedUntil())
                .isEqualTo(NOW.minusHours(3).plusDays(BOOST_DAYS * 2));
    }

    @Test
    @DisplayName("부스트가 끝난 뒤 다시 결제하면 새 결제 시각 기준으로 순서가 정해진다")
    void reboostAfterExpiry_usesNewPaymentTime() {
        Project reboosted = save("끝난 뒤 다시 결제");
        Project other = save("그 사이 결제");
        boost(reboosted, NOW.minusDays(10));      // NOW - 3일에 끝남
        boost(other, NOW.minusHours(2));
        boost(reboosted, NOW.minusHours(1));      // 새 부스트 → 결제 시각은 other보다 늦다
        flushAndClear();

        assertThat(ids(search())).containsExactly(other.getId(), reboosted.getId());
    }

    @Test
    @DisplayName("페이징: 고정 공고는 첫 페이지에만 나오고 전체 개수는 그대로다")
    void paging() {
        Project a = save("A");
        Project b = save("B");
        Project c = save("C");
        Project boosted = save("부스트");
        Project d = save("D");
        boost(boosted, NOW.minusHours(1));
        flushAndClear();

        PageResponse<ProjectSummaryResponse> first = projectService.search(ProjectSearchCondition.empty(), PageRequest.of(0, 2));
        PageResponse<ProjectSummaryResponse> second = projectService.search(ProjectSearchCondition.empty(), PageRequest.of(1, 2));
        PageResponse<ProjectSummaryResponse> third = projectService.search(ProjectSearchCondition.empty(), PageRequest.of(2, 2));

        assertThat(ids(first)).containsExactly(boosted.getId(), d.getId());
        assertThat(ids(second)).containsExactly(c.getId(), b.getId());
        assertThat(ids(third)).containsExactly(a.getId());
        assertThat(first.totalElements()).isEqualTo(5);
    }

    @Test
    @DisplayName("검색 조건에 안 맞는 부스트 공고는 고정되지 않고, 고정 자리도 차지하지 않는다")
    void pinnedWithinCondition() {
        Project matched = save("CommitMate 백엔드");
        Project otherBoosted = save("날씨 앱");
        boost(otherBoosted, NOW.minusHours(2));
        boost(matched, NOW.minusHours(1));
        flushAndClear();

        PageResponse<ProjectSummaryResponse> page = projectService.search(
                new ProjectSearchCondition("commitmate", null, null, null), FIRST_PAGE);

        assertThat(ids(page)).containsExactly(matched.getId());
        assertThat(page.content().getFirst().boosted()).isTrue();
    }

    // ---- helpers ----

    private PageResponse<ProjectSummaryResponse> search() {
        return projectService.search(ProjectSearchCondition.empty(), FIRST_PAGE);
    }

    private static List<Long> ids(PageResponse<ProjectSummaryResponse> page) {
        return page.content().stream().map(ProjectSummaryResponse::id).toList();
    }

    /** paidAt에 결제가 끝난 것처럼 부스트를 건다 (PaymentService가 하는 것과 같은 호출) */
    private void boost(Project project, LocalDateTime paidAt) {
        project.extendBoost(paidAt, BOOST_DAYS);
    }

    /** 저장 순서가 곧 등록 순서(createdAt, 같으면 id)다 */
    private Project save(String title) {
        LocalDate deadline = NOW.toLocalDate().plusDays(14);
        Project project = Project.builder()
                .leaderId(1L)
                .title(title)
                .description("설명")
                .fields(Set.of(ProjectField.WEB))
                .deadline(deadline)
                .startDate(deadline.plusDays(3))
                .endDate(deadline.plusDays(40))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(SkillCategory.BACKEND, 2);
        project.addSkill(em.getReference(Skill.class, spring), true, ProjectSkill.DEFAULT_LEVEL);
        return projectRepository.save(project);
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }
}
