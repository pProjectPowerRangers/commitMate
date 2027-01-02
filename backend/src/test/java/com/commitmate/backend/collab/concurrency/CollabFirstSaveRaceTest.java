package com.commitmate.backend.collab.concurrency;

import com.commitmate.backend.collab.*;
import com.commitmate.backend.collab.dto.AvailabilityUpdateRequest;
import com.commitmate.backend.collab.dto.MeetingCreateRequest;
import com.commitmate.backend.collab.dto.ProgressUpdateRequest;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.global.exception.BusinessException;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 협업 공간 "처음 저장" 경합. 행이 없을 때 두 요청이 동시에 오면 둘 다 "없음"을 보고 INSERT 한다
 * → 유니크 제약이 한쪽을 막는데, 그 예외(DataIntegrityViolationException)를 아무도 처리하지 않으면 500.
 *
 * <p>대상 (모두 findBy… → 없으면 save 패턴, 테이블에 유니크 제약 있음):
 * 출석 checkIn() / 가능 시간 updateMyAvailability() / 진행 단계 updateProgress()
 *
 * <p>올바른 결과: 모든 요청이 성공(같은 사람이 두 번 누른 것과 같음)하고, 행은 하나만 남는다.
 * 모임 추가 TeamMeetingService.create()는 덮어쓰기가 아니라서 하나만 성공하고 나머지는 409다.
 *
 * <p>C-6과 같은 방식: 테스트 트랜잭션을 끄고(NOT_SUPPORTED) 준비 데이터는 직접 커밋, 스레드들이 출발선(latch)에서 동시에 출발.
 * DB: 기본 H2. 환경 변수 COLLAB_DB_URL·COLLAB_DB_USER·COLLAB_DB_PW를 주면 그 DB(MySQL)로 돈다.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=${COLLAB_DB_URL:jdbc:h2:mem:collab;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${COLLAB_DB_USER:sa}",
        "spring.datasource.password=${COLLAB_DB_PW:}",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, TimeConfig.class, TeamService.class, UserService.class, SkillService.class,
        WorkspaceService.class, TeamMeetingService.class})
@DisplayName("협업 공간 처음 저장 동시 요청")
class CollabFirstSaveRaceTest {

    static final int THREADS = 8;
    static final int ROUNDS = 20;

    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired WorkspaceService workspaceService;
    @Autowired TeamMeetingService meetingService;
    @Autowired AttendanceRepository attendanceRepository;
    @Autowired MemberAvailabilityRepository availabilityRepository;
    @Autowired TeamMeetingRepository meetingRepository;
    @Autowired ProjectProgressRepository progressRepository;
    @Autowired Clock clock;

    record Team2(Long projectId, Long leaderId) {}

    @Test @DisplayName("출석: 같은 사람이 동시에 여러 번 눌러도 전부 성공하고 기록은 하나")
    void checkIn() throws Exception {
        runRounds("checkIn", t -> workspaceService.checkIn(t.projectId(), t.leaderId()),
                t -> attendanceRepository.findAll().stream().filter(a -> a.getProjectId().equals(t.projectId())).count());
    }

    @Test @DisplayName("가능 시간: 같은 사람이 동시에 저장해도 전부 성공하고 행은 하나")
    void availability() throws Exception {
        String slots = "1".repeat(105);
        runRounds("availability", t -> {
                    workspaceService.updateMyAvailability(t.projectId(), t.leaderId(), new AvailabilityUpdateRequest(slots));
                    return null;
                },
                t -> availabilityRepository.findAllByProjectId(t.projectId()).size());
    }

    @Test @DisplayName("모임: 같은 모임을 동시에 추가하면 하나만 생기고 나머지는 409 (500 없음)")
    void meeting() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            Team2 team = prepare("meeting-" + round);
            LocalDate first = LocalDate.now(clock).plusDays(8);   // prepare()의 프로젝트 시작일
            List<String> outcomes = race(team, t -> {
                meetingService.create(t.projectId(), t.leaderId(), new MeetingCreateRequest(first, 19, 21, true));
                return null;
            });
            assertThat(outcomes).containsOnly("OK", "COLLAB_016").containsOnlyOnce("OK");
            assertThat(meetingRepository.findAllByProjectId(team.projectId())).hasSize(1);
        }
    }

    @Test @DisplayName("진행 단계: 팀장이 처음 저장을 동시에 해도 전부 성공하고 행은 하나")
    void progress() throws Exception {
        runRounds("progress", t -> workspaceService.updateProgress(t.projectId(), t.leaderId(),
                        new ProgressUpdateRequest(ProjectProgress.DEFAULT_STAGES, 1)),
                t -> progressRepository.findByProjectId(t.projectId()).isPresent() ? 1 : 0);
    }

    /** ROUNDS판 돌리고 응답 종류별 개수를 로그로 남긴 뒤, 모두 성공·행 하나인지 확인한다 */
    private void runRounds(String name, Function<Team2, Object> call, Function<Team2, Number> rows) throws Exception {
        Map<String, Integer> outcomes = new TreeMap<>();
        int wrongRows = 0;
        for (int round = 0; round < ROUNDS; round++) {
            Team2 team = prepare(name + "-" + round);
            race(team, call).forEach(o -> outcomes.merge(o, 1, Integer::sum));
            if (rows.apply(team).longValue() != 1) wrongRows++;
        }
        System.out.printf("[COLLAB] %-12s 요청 %d개 (%d판 x %d스레드) | 결과 %s | 행이 1개가 아닌 판 %d%n",
                name, ROUNDS * THREADS, ROUNDS, THREADS, outcomes, wrongRows);
        assertThat(outcomes).containsOnlyKeys("OK");
        assertThat(wrongRows).isZero();
    }

    private List<String> race(Team2 team, Function<Team2, Object> call) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    call.apply(team);
                    return "OK";
                } catch (BusinessException e) {
                    return e.getErrorCode().getCode();          // 409 등 우리가 정한 응답
                } catch (Exception e) {
                    return e.getClass().getSimpleName();        // 처리 안 된 예외 = 사용자에겐 500
                }
            }));
        }
        ready.await();
        start.countDown();
        List<String> results = new ArrayList<>();
        for (Future<String> f : futures) results.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdown();
        return results;
    }

    /** 팀장 혼자인 프로젝트 하나를 커밋해 둔다 */
    private Team2 prepare(String title) {
        return tx.execute(s -> {
            User leader = new User(title + "@collab.test", "pw", "팀장");
            em.persist(leader);
            LocalDate d = LocalDate.now(clock).plusDays(7);
            Project p = Project.builder().leaderId(leader.getId()).title(title).description("동시성")
                    .fields(Set.of(ProjectField.WEB)).deadline(d).startDate(d.plusDays(1)).endDate(d.plusDays(30))
                    .weeklyHours(10).timeSlots(Set.of(TimeSlot.WEEKEND)).build();
            p.addRole(SkillCategory.BACKEND, 2);
            Skill required = new Skill("Req-" + title, SkillCategory.BACKEND);
            em.persist(required);
            p.addSkill(required, true, 2);
            p.assignLeaderRole(SkillCategory.BACKEND);
            projectRepository.save(p);
            teamRepository.save(Team.createWithLeader(p, leader.getId(), SkillCategory.BACKEND, LocalDateTime.now(clock)));
            return new Team2(p.getId(), leader.getId());
        });
    }
}
