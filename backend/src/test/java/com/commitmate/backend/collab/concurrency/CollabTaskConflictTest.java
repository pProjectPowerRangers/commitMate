package com.commitmate.backend.collab.concurrency;

import com.commitmate.backend.collab.*;
import com.commitmate.backend.collab.dto.TaskCreateRequest;
import com.commitmate.backend.collab.dto.TaskResponse;
import com.commitmate.backend.collab.dto.TaskStatusRequest;
import com.commitmate.backend.collab.dto.TaskUpdateRequest;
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
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 할 일 동시 수정 (낙관적 락). 두 가지 겹침을 나눠서 본다.
 * <ol>
 *   <li>화면을 연 뒤 남이 고침 (몇 초~몇 분 차이): 요청마다 새로 읽으니 @Version만으로는 못 잡는다 → 화면이 보낸 version 비교</li>
 *   <li>같은 순간 겹침 (몇 ms 차이): 둘 다 같은 version을 읽고 통과 → UPDATE·DELETE의 "where version = ?"가 잡는다</li>
 * </ol>
 * 올바른 결과: 덮어쓰기 없음, 진 쪽은 409 COLLAB_013, 500 없음.
 *
 * <p>DB: 기본 H2. 환경 변수 COLLAB_DB_URL·COLLAB_DB_USER·COLLAB_DB_PW를 주면 그 DB(MySQL)로 돈다 (CollabFirstSaveRaceTest와 같음).
 */
@DataJpaTest(properties = {
        "spring.datasource.url=${COLLAB_DB_URL:jdbc:h2:mem:collab-task;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${COLLAB_DB_USER:sa}",
        "spring.datasource.password=${COLLAB_DB_PW:}",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, TimeConfig.class, TeamService.class, UserService.class, SkillService.class,
        WorkspaceService.class})
@DisplayName("할 일 동시 수정 (낙관적 락)")
class CollabTaskConflictTest {

    static final int THREADS = 8;
    static final int ROUNDS = 20;
    static final String CONFLICT = CollabErrorCode.TASK_CONFLICT.getCode();   // COLLAB_013

    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired TeamService teamService;
    @Autowired WorkspaceService workspaceService;
    @Autowired TeamTaskRepository taskRepository;
    @Autowired Clock clock;

    record Board(Long projectId, Long leaderId, Long memberId, Long taskId) {}

    @Test @DisplayName("옛 화면 기준으로 저장하면 409 COLLAB_013, 먼저 저장한 사람의 수정이 남는다")
    void staleScreen() {
        Board b = prepare("stale");
        TaskResponse seenByLeader = workspaceService.getWorkspace(b.projectId(), b.leaderId()).tasks().get(0);
        TaskResponse seenByMember = workspaceService.getWorkspace(b.projectId(), b.memberId()).tasks().get(0);
        LocalDate due = LocalDate.now(clock).plusDays(2);

        TaskResponse saved = workspaceService.editTask(b.projectId(), b.taskId(), b.leaderId(),
                new TaskUpdateRequest(seenByLeader.title(), b.memberId(), due, seenByLeader.version()));
        assertThat(saved.version()).isEqualTo(seenByLeader.version() + 1);   // 응답에 올라간 version이 담긴다

        assertThatThrownBy(() -> workspaceService.editTask(b.projectId(), b.taskId(), b.memberId(),
                new TaskUpdateRequest("로그인 API + 테스트", seenByMember.assigneeId(), seenByMember.dueDate(), seenByMember.version())))
                .isInstanceOf(CollabException.class)
                .extracting("errorCode").isEqualTo(CollabErrorCode.TASK_CONFLICT);

        TaskResponse now = workspaceService.getWorkspace(b.projectId(), b.leaderId()).tasks().get(0);
        System.out.printf("[COLLAB] stale-screen 팀장 저장(담당자·마감) → 팀원 옛 화면으로 저장 → 409 %s, 최종 제목='%s' 담당자=%d 마감=%s%n",
                CONFLICT, now.title(), now.assigneeId(), now.dueDate());
        assertThat(now.assigneeId()).isEqualTo(b.memberId());
        assertThat(now.dueDate()).isEqualTo(due);

        // 새로 받은 version으로 다시 하면 된다
        workspaceService.editTask(b.projectId(), b.taskId(), b.memberId(),
                new TaskUpdateRequest("로그인 API + 테스트", now.assigneeId(), now.dueDate(), now.version()));
    }

    @Test @DisplayName("같은 version으로 동시에 고치면 한 명만 성공, 나머지는 409 (500 없음)")
    void simultaneousEdits() throws Exception {
        runRounds("edit", b -> i -> workspaceService.editTask(b.projectId(), b.taskId(), b.leaderId(),
                        new TaskUpdateRequest("제목 " + i, null, null, 0L)),
                (b, outcomes) -> assertThat(outcomes.getOrDefault("OK", 0)).isEqualTo(1));
    }

    @Test @DisplayName("상태를 동시에 바꿔도 500 없음: version은 1 이상, 성공 수 이하 (이미 같은 상태면 UPDATE 없이 성공)")
    void simultaneousStatus() throws Exception {
        TaskStatus[] statuses = TaskStatus.values();
        runRounds("status", b -> i -> workspaceService.changeTaskStatus(b.projectId(), b.taskId(), b.leaderId(),
                        new TaskStatusRequest(statuses[i % statuses.length])),
                (b, outcomes) -> assertThat(taskRepository.findById(b.taskId()).orElseThrow().getVersion())
                        .isBetween(1L, (long) outcomes.getOrDefault("OK", 0)));
    }

    @Test @DisplayName("고치기와 지우기가 겹쳐도 500 없음: 지워졌거나(404·409) 고쳐졌거나 둘 중 하나")
    void editVersusDelete() throws Exception {
        runRounds("edit-delete", b -> i -> {
                    if (i % 2 == 0) {
                        workspaceService.deleteTask(b.projectId(), b.taskId(), b.memberId());
                        return null;
                    }
                    return workspaceService.editTask(b.projectId(), b.taskId(), b.leaderId(),
                            new TaskUpdateRequest("제목 " + i, null, null, 0L));
                },
                (b, outcomes) -> { });
    }

    interface Check { void accept(Board board, Map<String, Integer> outcomes); }

    /** ROUNDS판 돌리고 결과를 로그로 남긴다. 어느 판이든 성공·우리가 정한 4xx 말고 다른 예외(=500)가 나오면 실패 */
    private void runRounds(String name, java.util.function.Function<Board, IntFunction<Object>> call, Check check) throws Exception {
        Map<String, Integer> total = new TreeMap<>();
        for (int round = 0; round < ROUNDS; round++) {
            Board b = prepare(name + "-" + round);
            Map<String, Integer> outcomes = race(call.apply(b));
            outcomes.forEach((k, v) -> total.merge(k, v, Integer::sum));
            check.accept(b, outcomes);
        }
        System.out.printf("[COLLAB] task-%-11s 요청 %d개 (%d판 x %d스레드) | 결과 %s%n", name, ROUNDS * THREADS, ROUNDS, THREADS, total);
        assertThat(total.keySet()).isSubsetOf("OK", CONFLICT, CollabErrorCode.TASK_NOT_FOUND.getCode());
    }

    private Map<String, Integer> race(IntFunction<Object> call) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            int n = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    call.apply(n);
                    return "OK";
                } catch (BusinessException e) {
                    return e.getErrorCode().getCode();
                } catch (Exception e) {
                    return e.getClass().getSimpleName();   // 처리 안 된 예외 = 사용자에겐 500
                }
            }));
        }
        ready.await();
        start.countDown();
        Map<String, Integer> outcomes = new TreeMap<>();
        for (Future<String> f : futures) outcomes.merge(f.get(30, TimeUnit.SECONDS), 1, Integer::sum);
        pool.shutdown();
        return outcomes;
    }

    /** 팀장 + 팀원 한 명, 할 일 하나(version 0)를 커밋해 둔다 */
    private Board prepare(String title) {
        Long[] ids = tx.execute(s -> {
            User leader = new User(title + "-l@collab.test", "pw", "팀장");
            User member = new User(title + "-m@collab.test", "pw", "팀원");
            em.persist(leader);
            em.persist(member);
            LocalDate d = LocalDate.now(clock).plusDays(7);
            Project p = Project.builder().leaderId(leader.getId()).title(title).description("동시성")
                    .fields(Set.of(ProjectField.WEB)).deadline(d).startDate(d.plusDays(1)).endDate(d.plusDays(30))
                    .weeklyHours(10).timeSlots(Set.of(TimeSlot.WEEKEND)).build();
            p.addRole(SkillCategory.BACKEND, 2);
            p.addRole(SkillCategory.FRONTEND, 1);
            Skill required = new Skill("Req-task-" + title, SkillCategory.BACKEND);
            em.persist(required);
            p.addSkill(required, true, 2);
            p.assignLeaderRole(SkillCategory.BACKEND);
            projectRepository.save(p);
            teamRepository.save(Team.createWithLeader(p, leader.getId(), SkillCategory.BACKEND, LocalDateTime.now(clock)));
            return new Long[]{p.getId(), leader.getId(), member.getId()};
        });
        tx.executeWithoutResult(s -> teamService.addMember(ids[0], ids[2], SkillCategory.FRONTEND, LocalDateTime.now(clock)));
        Long taskId = workspaceService.addTask(ids[0], ids[1], new TaskCreateRequest("로그인 API", null, null)).id();
        return new Board(ids[0], ids[1], ids[2], taskId);
    }
}
