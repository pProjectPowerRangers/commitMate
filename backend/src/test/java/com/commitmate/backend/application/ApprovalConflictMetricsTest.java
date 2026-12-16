package com.commitmate.backend.application;

import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectException;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.team.TeamRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

/**
 * 승인 409 원인별 지표 테스트 (#136 모니터링 후속).
 *
 * <p>ApplicationService.approve()가 409로 끝날 때 commitmate.approval.conflicts{reason=에러 코드}가 1 오르는지,
 * 404·403은 세지 않는지, 낙관적 락 재시도가 commitmate.approval.retries에 잡히는지 본다.
 * 실제 서버에서는 Actuator가 레지스트리를 만들지만, 여기서는 메모리용(SimpleMeterRegistry)을 빈으로 넣어 값을 직접 읽는다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TimeConfig.class, ProjectService.class, SkillService.class, TeamService.class,
        ApplicationService.class, ApprovalLocker.class, SimpleMeterRegistry.class})
@DisplayName("승인 409 원인별 지표")
class ApprovalConflictMetricsTest {

    static final Long LEADER = 1000L;

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired ApplicationService applicationService;
    @Autowired MeterRegistry meterRegistry;
    @Autowired Clock clock;
    @MockitoSpyBean ApprovalLocker approvalLocker;   // 진짜 락(기본 PESSIMISTIC)을 쓰되, 낙관적 락 충돌 테스트에서만 바꿔 끼운다

    Long projectId;
    Long user1, user2;

    // 테스트끼리 스프링 컨텍스트(레지스트리)를 같이 써서 값이 쌓인다 → 테스트 시작 때 값을 적어 두고 "늘어난 만큼"만 본다
    final Map<String, Double> before = new HashMap<>();

    @BeforeEach
    void setUp() {
        meterRegistry.getMeters().forEach(m -> {
            if (m instanceof Counter c) before.put(key(c), c.count());
        });
        Skill java = new Skill("Java", SkillCategory.BACKEND);
        em.persist(java);
        LocalDate deadline = LocalDate.now(clock).plusDays(7);
        Project project = Project.builder().leaderId(LEADER).title("지표").description("409 원인별")
                .fields(Set.of(ProjectField.WEB)).deadline(deadline).startDate(deadline.plusDays(1))
                .endDate(deadline.plusDays(30)).weeklyHours(10).timeSlots(Set.of(TimeSlot.WEEKEND)).build();
        project.addRole(SkillCategory.BACKEND, 2);    // 팀장 포함 → 남은 1자리
        project.addRole(SkillCategory.FRONTEND, 1);   // 남은 1자리 (모집이 마감되지 않게)
        project.addSkill(java, true, 2);
        project.assignLeaderRole(SkillCategory.BACKEND);
        projectRepository.save(project);
        teamRepository.save(Team.createWithLeader(project, LEADER, SkillCategory.BACKEND, LocalDateTime.now(clock)));
        projectId = project.getId();
        user1 = saveUser("m1@test.com", java);
        user2 = saveUser("m2@test.com", java);
    }

    Long saveUser(String email, Skill skill) {
        User user = new User(email, "encoded-password", "지표");
        user.addSkill(skill, 2);
        em.persist(user);
        return user.getId();
    }

    Long applyBackend(Long userId) {
        return applicationService.apply(userId, projectId,
                new ApplicationCreateRequest(SkillCategory.BACKEND, "같이 하고 싶어요")).applicationId();
    }

    static String key(Counter c) {
        return c.getId().toString();    // 이름 + 태그
    }

    /** 이 테스트에서 늘어난 값 (시작 때 값을 뺀다). 한 번도 안 셌으면 0 */
    double increase(Counter c) {
        return c == null ? 0 : c.count() - before.getOrDefault(key(c), 0.0);
    }

    double conflicts(String reason) {
        return increase(meterRegistry.find(ApplicationService.CONFLICT_METRIC).tags("reason", reason).counter());
    }

    double retries() {
        return increase(meterRegistry.find(ApplicationService.RETRY_METRIC).counter());
    }

    @Test
    @DisplayName("정원이 찬 역할 승인(PROJECT_008)은 reason=PROJECT_008로 1 오른다")
    void roleFull() {
        Long first = applyBackend(user1);
        Long second = applyBackend(user2);
        applicationService.approve(LEADER, first);          // BACKEND 2/2

        assertThatThrownBy(() -> applicationService.approve(LEADER, second))
                .isInstanceOf(ProjectException.class);

        System.out.println("[METRIC] PROJECT_008 = " + conflicts("PROJECT_008"));
        assertThat(conflicts("PROJECT_008")).isEqualTo(1);
        assertThat(conflicts("APPLY_008")).isZero();
    }

    @Test
    @DisplayName("이미 승인한 지원서를 또 승인(APPLY_008)하면 reason=APPLY_008로 1 오른다")
    void alreadyDecided() {
        Long id = applyBackend(user1);
        applicationService.approve(LEADER, id);

        assertThatThrownBy(() -> applicationService.approve(LEADER, id))
                .isInstanceOf(InvalidApplicationStateException.class);

        System.out.println("[METRIC] APPLY_008 = " + conflicts("APPLY_008"));
        assertThat(conflicts("APPLY_008")).isEqualTo(1);
    }

    @Test
    @DisplayName("팀장이 아님(403)·지원서 없음(404)은 409가 아니라서 세지 않는다")
    void notConflict() {
        Long id = applyBackend(user1);

        assertThatThrownBy(() -> applicationService.approve(user2, id)).isInstanceOf(ApplyException.class);      // 403
        assertThatThrownBy(() -> applicationService.approve(LEADER, 9999L)).isInstanceOf(ApplyException.class);  // 404

        double total = meterRegistry.find(ApplicationService.CONFLICT_METRIC).counters().stream()
                .mapToDouble(this::increase).sum();
        System.out.println("[METRIC] 403·404 뒤 409 합계 = " + total);
        assertThat(total).isZero();
    }

    @Test
    @DisplayName("승인을 한 번도 안 해도 409 원인 5개·재시도 지표가 0으로 있다 (그래프에 '데이터 없음' 대신 0)")
    void zeroAtStart() {
        for (String reason : List.of("APPLY_003", "APPLY_008", "APPLY_009", "PROJECT_008", "TEAM_001")) {
            Counter c = meterRegistry.find(ApplicationService.CONFLICT_METRIC)
                    .tags("reason", reason, "lock_mode", "PESSIMISTIC").counter();
            System.out.println("[METRIC] 승인 전 " + reason + " = " + (c == null ? "없음" : increase(c)));
            assertThat(c).as(reason).isNotNull();
            assertThat(increase(c)).isZero();
        }
        Counter retry = meterRegistry.find(ApplicationService.RETRY_METRIC).tags("lock_mode", "PESSIMISTIC").counter();
        System.out.println("[METRIC] 승인 전 retries = " + (retry == null ? "없음" : increase(retry)));
        assertThat(retry).isNotNull();
        assertThat(increase(retry)).isZero();
    }

    @Test
    @DisplayName("낙관적 락 충돌이 3번 이어지면 재시도 2번 + reason=APPLY_009 1번")
    void optimisticConflict() {
        Long id = applyBackend(user1);
        // 진짜 동시 요청 대신, 락을 걸 때마다 "다른 승인이 먼저 커밋함" 예외가 나게 바꾼다 (낙관적 락 모드처럼 재시도 허용)
        doReturn(true).when(approvalLocker).retriesOnConflict();
        doThrow(new ObjectOptimisticLockingFailureException(Project.class, projectId))
                .when(approvalLocker).lockForApproval(any(), any());

        assertThatThrownBy(() -> applicationService.approve(LEADER, id))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);   // 핸들러가 409 APPLY_009로 바꾸는 예외

        System.out.println("[METRIC] retries = " + retries() + ", APPLY_009 = " + conflicts("APPLY_009"));
        assertThat(retries()).isEqualTo(ApplicationService.MAX_APPROVE_ATTEMPTS - 1);  // 첫 시도 + 재시도 2번
        assertThat(conflicts("APPLY_009")).isEqualTo(1);
    }
}
