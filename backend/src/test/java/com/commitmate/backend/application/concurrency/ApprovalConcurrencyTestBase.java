package com.commitmate.backend.application.concurrency;

import com.commitmate.backend.application.ApplicationRepository;
import com.commitmate.backend.application.ApplicationService;
import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.application.ApplyException;
import com.commitmate.backend.application.InvalidApplicationStateException;
import com.commitmate.backend.application.ApprovalLocker;
import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.global.exception.BusinessException;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.*;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * C-6 승인 동시성 테스트의 공통 부분. 락 방식(lock-mode)만 바꾼 하위 클래스 3개가 같은 시나리오를 돌린다.
 *
 * <p>시나리오 (한 판): 팀장 포함 BACKEND 4자리(남은 3) + FRONTEND 2자리(남은 2) = 빈자리 5개.
 * 지원자 10명(BACKEND 6, FRONTEND 4)을 10개 스레드가 "동시에" 승인한다.
 * 올바른 결과: 정확히 5명만 승인, 프로젝트는 CLOSED, 검토 중(PENDING)으로 남은 지원서 0개.
 *
 * <p>@Transactional(NOT_SUPPORTED): 테스트 전체를 트랜잭션 하나로 묶으면 동시 상황을 만들 수 없다.
 * 그래서 준비 데이터는 TransactionTemplate으로 직접 커밋하고, 판마다 새 프로젝트를 만든다.
 *
 * <p>DB: 기본은 H2. 환경 변수 C6_DB_URL·C6_DB_USER·C6_DB_PW를 주면 그 DB(MySQL)로 돈다.
 * MySQL 기본 격리 수준(REPEATABLE READ)이 H2와 달라서, 비교표는 MySQL 결과를 기준으로 한다.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=${C6_DB_URL:jdbc:h2:mem:c6;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${C6_DB_USER:sa}",
        "spring.datasource.password=${C6_DB_PW:}",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, TimeConfig.class, ProjectService.class, SkillService.class, TeamService.class,
        ApplicationService.class, ApprovalLocker.class, SimpleMeterRegistry.class})   // 지표: 서버의 /actuator/prometheus 대신 메모리에서 읽는다
abstract class ApprovalConcurrencyTestBase {

    static final Long LEADER = 1000L;
    static final int THREADS = 10;
    static final int ROUNDS = 20;
    static final int OPEN_SLOTS = 5;

    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired ApplicationRepository applicationRepository;
    @Autowired ApplicationService applicationService;
    @Autowired ApprovalLocker approvalLocker;
    @Autowired Clock clock;
    @Autowired MeterRegistry meterRegistry;

    /** 여러 판을 합친 결과 */
    static final class Summary {
        final Map<String, Integer> outcomes = new TreeMap<>(); // 응답 종류별 개수 (OK, PROJECT_008, APPLY_009 ...)
        final List<Long> latenciesMicros = new ArrayList<>();   // 요청 하나의 처리 시간
        int overfilled;      // 정원 초과한 판 수 (승인된 사람 > 빈자리, 또는 충원 수 > 정원)
        int notClosed;       // 정원은 다 찼는데 RECRUITING으로 남은 판 수
        int pendingLeft;     // 정원은 다 찼는데 PENDING 지원서가 남은 판 수
        int wrongApproved;   // 승인된 지원서 수 ≠ 빈자리 5개인 판 수

        int count(String key) { return outcomes.getOrDefault(key, 0); }

        long percentileMs(double p) {
            List<Long> sorted = new ArrayList<>(latenciesMicros);
            Collections.sort(sorted);
            int idx = (int) Math.ceil(p * sorted.size()) - 1;
            return Math.round(sorted.get(Math.max(idx, 0)) / 1000.0);
        }

        long avgMs() {
            return Math.round(latenciesMicros.stream().mapToLong(Long::longValue).average().orElse(0) / 1000.0);
        }

        String line(String mode, long totalMs) {
            int total = latenciesMicros.size();
            return String.format(
                    "[C6] %-11s 요청 %d개 | 승인 %d | 정원참·마감·이미처리(정상 거절) %d | 락충돌 APPLY_009 %d (%.1f%%) | 기타 %s%n"
                            + "     응답시간 평균 %dms, p95 %dms, 최대 %dms | 전체 %dms | 정원초과 %d판, 마감누락 %d판, PENDING남음 %d판, 승인수 틀림 %d판 (총 %d판)",
                    mode, total, count("OK"),
                    count("PROJECT_008") + count("APPLY_003") + count("APPLY_008"),
                    count("APPLY_009"), 100.0 * count("APPLY_009") / total, others(),
                    avgMs(), percentileMs(0.95), percentileMs(1.0), totalMs,
                    overfilled, notClosed, pendingLeft, wrongApproved, ROUNDS);
        }

        private Map<String, Integer> others() {
            Map<String, Integer> m = new TreeMap<>(outcomes);
            List.of("OK", "PROJECT_008", "APPLY_003", "APPLY_008", "APPLY_009").forEach(m::remove);
            return m;
        }
    }

    record Round(Long projectId, List<Long> applicationIds) {}

    /** 한 판 준비: 프로젝트·팀(팀장 포함)·지원자 10명·지원서 10개를 커밋해 둔다 */
    Round prepare(int round) {
        Long projectId = tx.execute(s -> {
            LocalDate d = LocalDate.now(clock).plusDays(7);
            Project p = Project.builder().leaderId(LEADER).title("C6-" + round).description("동시성")
                    .fields(Set.of(ProjectField.WEB)).deadline(d).startDate(d.plusDays(1)).endDate(d.plusDays(30))
                    .weeklyHours(10).timeSlots(Set.of(TimeSlot.WEEKEND)).build();
            p.addRole(SkillCategory.BACKEND, 4);    // 팀장 포함 → 남은 3
            p.addRole(SkillCategory.FRONTEND, 2);   // 남은 2
            Skill required = new Skill("Req-" + getClass().getSimpleName() + "-" + p.getTitle(), SkillCategory.BACKEND);
            em.persist(required);   // project_skill이 FK로 가리키므로 먼저 저장
            p.addSkill(required, true, 2);
            p.assignLeaderRole(SkillCategory.BACKEND);
            projectRepository.save(p);
            teamRepository.save(Team.createWithLeader(p, LEADER, SkillCategory.BACKEND, LocalDateTime.now(clock)));
            return p.getId();
        });
        List<Long> userIds = tx.execute(s -> {
            Skill java = new Skill("Java-" + getClass().getSimpleName() + round, SkillCategory.BACKEND);
            em.persist(java);
            List<Long> ids = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                User u = new User(getClass().getSimpleName() + round + "-" + i + "@c6.test", "pw", "지원자" + i);
                u.addSkill(java, 2);
                em.persist(u);
                ids.add(u.getId());
            }
            return ids;
        });
        List<Long> applicationIds = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            SkillCategory role = i < 6 ? SkillCategory.BACKEND : SkillCategory.FRONTEND;
            applicationIds.add(applicationService.apply(userIds.get(i), projectId,
                    new ApplicationCreateRequest(role, "같이 하고 싶어요")).applicationId());
        }
        return new Round(projectId, applicationIds);
    }

    /** 10개 스레드가 출발선(latch)에서 기다렸다가 동시에 승인한다 */
    void race(Round round, Summary summary) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        List<Long> latencies = Collections.synchronizedList(new ArrayList<>());
        for (Long applicationId : round.applicationIds()) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                long t0 = System.nanoTime();
                try {
                    applicationService.approve(LEADER, applicationId);
                    return "OK";
                } catch (ApplyException e) {                    // 자식 예외를 부모(BusinessException)보다 먼저 잡는다 (#86 이후 둘 다 BusinessException)
                    return e.getErrorCode().getCode();          // APPLY_003 ...
                } catch (InvalidApplicationStateException e) {
                    return "APPLY_008";                         // 409 APPLY_008로 응답되는 예외
                } catch (BusinessException e) {
                    return e.getErrorCode().getCode();          // PROJECT_008 ...
                } catch (ObjectOptimisticLockingFailureException e) {
                    return "APPLY_009";                         // 핸들러가 409 APPLY_009로 바꾸는 예외
                } catch (Exception e) {
                    return e.getClass().getSimpleName();
                } finally {
                    latencies.add((System.nanoTime() - t0) / 1000);
                }
            }));
        }
        ready.await();
        start.countDown();
        for (Future<String> f : futures) {
            summary.outcomes.merge(f.get(30, TimeUnit.SECONDS), 1, Integer::sum);
        }
        pool.shutdown();
        summary.latenciesMicros.addAll(latencies);
        check(round, summary);
    }

    /** 끝난 뒤 DB 상태로 규칙(정원·마감·남은 지원서)을 확인한다 */
    void check(Round round, Summary summary) {
        tx.executeWithoutResult(s -> {
            Project p = projectRepository.findById(round.projectId()).orElseThrow();
            boolean over = p.getRoles().stream().anyMatch(r -> r.getFilled() > r.getCapacity());
            List<ApplicationStatus> statuses = round.applicationIds().stream()
                    .map(id -> applicationRepository.findById(id).orElseThrow().getStatus()).toList();
            long approved = statuses.stream().filter(st -> st == ApplicationStatus.APPROVED).count();
            long pending = statuses.stream().filter(st -> st == ApplicationStatus.PENDING).count();
            // 충원 수 칸이 정원을 넘었거나, 충원 수는 맞는데 실제 승인된 사람이 빈자리보다 많으면(갱신 분실) 정원 초과
            if (over || approved > OPEN_SLOTS) summary.overfilled++;
            if (p.isAllRolesFull() && p.getStatus() == ProjectStatus.RECRUITING) summary.notClosed++;
            if (p.isAllRolesFull() && pending > 0) summary.pendingLeft++;
            if (approved != OPEN_SLOTS) summary.wrongApproved++;
        });
    }

    /**
     * 작은 시나리오: BACKEND 남은 1 + FRONTEND 남은 1에 서로 다른 역할 지원자 2명을 동시에 승인한다 (30판).
     * 둘 다 성공해 정원이 다 차야 하고, 그러면 프로젝트는 CLOSED, 기다리던 세 번째 지원서는 자동 거절이어야 한다.
     * 락이 없으면 두 승인이 서로의 결과를 못 봐서 "다 찼는데 모집 중"이 된다.
     *
     * @return 정원이 다 찼는데 RECRUITING이거나 PENDING이 남은 판 수
     */
    int raceTwoRoles(String label) throws Exception {
        int broken = 0;
        Map<String, Integer> outcomes = new TreeMap<>();
        for (int r = 0; r < 30; r++) {
            int round = 1000 + r;
            Long projectId = tx.execute(s -> {
                LocalDate d = LocalDate.now(clock).plusDays(7);
                Project p = Project.builder().leaderId(LEADER).title("C6-two-" + round).description("동시성")
                        .fields(Set.of(ProjectField.WEB)).deadline(d).startDate(d.plusDays(1)).endDate(d.plusDays(30))
                        .weeklyHours(10).timeSlots(Set.of(TimeSlot.WEEKEND)).build();
                p.addRole(SkillCategory.BACKEND, 2);    // 팀장 포함 → 남은 1
                p.addRole(SkillCategory.FRONTEND, 1);   // 남은 1
                Skill required = new Skill("Req-" + getClass().getSimpleName() + "-" + p.getTitle(), SkillCategory.BACKEND);
                em.persist(required);   // project_skill이 FK로 가리키므로 먼저 저장
                p.addSkill(required, true, 2);
                p.assignLeaderRole(SkillCategory.BACKEND);
                projectRepository.save(p);
                teamRepository.save(Team.createWithLeader(p, LEADER, SkillCategory.BACKEND, LocalDateTime.now(clock)));
                return p.getId();
            });
            List<Long> users = tx.execute(s -> {
                Skill java = new Skill("Java-two-" + getClass().getSimpleName() + round, SkillCategory.BACKEND);
                em.persist(java);
                List<Long> ids = new ArrayList<>();
                for (int i = 0; i < 3; i++) {
                    User u = new User(getClass().getSimpleName() + "two" + round + "-" + i + "@c6.test", "pw", "지원자" + i);
                    u.addSkill(java, 2);
                    em.persist(u);
                    ids.add(u.getId());
                }
                return ids;
            });
            Long backend = applicationService.apply(users.get(0), projectId, new ApplicationCreateRequest(SkillCategory.BACKEND, "동기")).applicationId();
            Long frontend = applicationService.apply(users.get(1), projectId, new ApplicationCreateRequest(SkillCategory.FRONTEND, "동기")).applicationId();
            Long waiting = applicationService.apply(users.get(2), projectId, new ApplicationCreateRequest(SkillCategory.BACKEND, "동기")).applicationId();

            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> fs = new ArrayList<>();
            for (Long id : List.of(backend, frontend)) {
                fs.add(pool.submit(() -> {
                    start.await();
                    try {
                        applicationService.approve(LEADER, id);
                        return "OK";
                    } catch (Exception e) {
                        return e.getClass().getSimpleName();
                    }
                }));
            }
            start.countDown();
            for (Future<String> f : fs) outcomes.merge(f.get(30, TimeUnit.SECONDS), 1, Integer::sum);
            pool.shutdown();

            boolean bad = Boolean.TRUE.equals(tx.execute(s -> {
                Project p = projectRepository.findById(projectId).orElseThrow();
                ApplicationStatus w = applicationRepository.findById(waiting).orElseThrow().getStatus();
                return p.isAllRolesFull() && (p.getStatus() == ProjectStatus.RECRUITING || w == ApplicationStatus.PENDING);
            }));
            if (bad) broken++;
        }
        System.out.println("[C6] " + label + " 다른 역할 2명 동시 승인 30판: " + outcomes + " → 다 찼는데 모집 중/검토 중 남음 " + broken + "판");
        return broken;
    }

    Summary runAll(String label) throws Exception {
        Summary summary = new Summary();
        Map<String, Double> metricsBefore = metrics();   // 같은 클래스의 다른 테스트가 센 값은 빼고 본다
        long t0 = System.nanoTime();
        for (int r = 0; r < ROUNDS; r++) {
            race(prepare(r), summary);
        }
        long totalMs = (System.nanoTime() - t0) / 1_000_000;
        System.out.println(summary.line(label, totalMs));
        Map<String, Double> diff = new TreeMap<>();
        metrics().forEach((k, v) -> {
            double d = v - metricsBefore.getOrDefault(k, 0.0);
            if (d > 0 || k.equals("retries") || k.equals("APPLY_009")) diff.put(k, d);
        });
        System.out.println("     서버 지표(그라파나에 보일 값) 409 원인별·재시도: " + diff);
        // 지표가 실제 응답과 같은지: 스레드가 받은 409 종류별 개수 = 서버가 센 개수
        for (String code : List.of("PROJECT_008", "APPLY_003", "APPLY_008", "APPLY_009")) {
            assertThat(diff.getOrDefault(code, 0.0)).as("지표 %s", code).isEqualTo((double) summary.count(code));
        }
        return summary;
    }

    /** ApplicationService가 센 승인 409 원인별 개수(reason 태그) + 재시도 횟수. 위 [C6] 줄의 응답 종류별 개수와 같아야 한다 */
    Map<String, Double> metrics() {
        Map<String, Double> m = new TreeMap<>();
        meterRegistry.find("commitmate.approval.conflicts").counters()
                .forEach(c -> m.merge(c.getId().getTag("reason"), c.count(), Double::sum));
        m.put("retries", meterRegistry.find("commitmate.approval.retries").counters().stream()
                .mapToDouble(Counter::count).sum());
        return m;
    }
}
