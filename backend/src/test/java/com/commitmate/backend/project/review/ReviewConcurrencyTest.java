package com.commitmate.backend.project.review;

import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.review.dto.ReviewCreateRequest;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillRepository;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.team.TeamRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import com.commitmate.backend.user.UserService;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 동시 평가 시 온도 정합성 (B-8, 상세 설계 8장 측정 계획 "동시 평가 시 온도 정합성 테스트").
 *
 * <p>온도를 "읽고 → 자바에서 더하고 → 저장"하면 동시에 들어온 평가가 같은 옛 값을 읽어 하나가 사라진다.
 * UserRepository.addTemperature는 UPDATE ... SET temperature = temperature + ? 라서 DB가 차례로 더한다.
 *
 * <p>@Transactional(NOT_SUPPORTED): 테스트를 트랜잭션 하나로 묶으면 동시 상황을 만들 수 없어서,
 * 준비 데이터는 TransactionTemplate으로 직접 커밋하고 평가는 스레드마다 각자 트랜잭션으로 보낸다 (C-6 테스트와 같은 방식).
 * DB는 이 테스트만 쓰는 H2 (다른 테스트와 데이터가 섞이지 않게).
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:b8review;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, TimeConfig.class, ReviewService.class, TeamService.class,
        UserService.class, SkillService.class})
@DisplayName("동시 평가 시 온도 정합성 (B-8)")
class ReviewConcurrencyTest {

    static final int THREADS = 10;

    @Autowired TransactionTemplate tx;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired UserRepository userRepository;
    @Autowired PeerReviewRepository reviewRepository;
    @Autowired SkillRepository skillRepository;
    @Autowired ReviewService reviewService;
    @Autowired Clock clock;

    /** 팀장(평가받는 사람) + 팀원 THREADS명, 30일 전 합류, 어제 완료. [0] = 프로젝트 id, [1] = 팀장, [2..] = 팀원 */
    List<Long> completedTeam(String prefix) {
        return tx.execute(status -> {
            LocalDateTime now = LocalDateTime.now(clock);
            List<Long> ids = new ArrayList<>();
            Long leader = userRepository.save(new User(prefix + "-leader@test.dev", "pw", "팀장")).getId();

            Project project = Project.builder()
                    .leaderId(leader).title("동시 평가").description("동시 평가 테스트")
                    .fields(Set.of(ProjectField.WEB))
                    .deadline(LocalDate.of(2026, 10, 1)).startDate(LocalDate.of(2026, 10, 2)).endDate(LocalDate.of(2026, 12, 31))
                    .weeklyHours(10).timeSlots(Set.of(TimeSlot.WEEKEND))
                    .build();
            project.addRole(SkillCategory.BACKEND, THREADS + 1);
            // project_skill이 FK로 가리키므로 먼저 저장 (#107). 기술 이름이 유니크라 테스트마다 다른 이름
            project.addSkill(skillRepository.save(new Skill("Req-" + prefix, SkillCategory.BACKEND)), true, 2);
            project.assignLeaderRole(SkillCategory.BACKEND);
            projectRepository.save(project);

            Team team = Team.createWithLeader(project, leader, SkillCategory.BACKEND, now.minusDays(30));
            ids.add(project.getId());
            ids.add(leader);
            for (int i = 0; i < THREADS; i++) {
                Long member = userRepository.save(new User(prefix + "-m" + i + "@test.dev", "pw", "팀원" + i)).getId();
                team.addMember(member, SkillCategory.BACKEND, now.minusDays(30));
                ids.add(member);
            }
            teamRepository.save(team);
            project.close();
            project.start();
            project.complete(now.minusDays(1));
            return ids;
        });
    }

    /** tasks를 THREADS개 스레드에서 한꺼번에 출발시킨다. 성공한 수를 돌려준다 */
    int runTogether(List<Runnable> tasks) throws InterruptedException {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        for (Runnable task : tasks) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    task.run();
                    success.incrementAndGet();
                } catch (Exception ignored) {
                    // 실패 종류는 아래 DB 상태로 확인한다
                }
            });
        }
        ready.await();
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        return success.get();
    }

    @Test
    @DisplayName("팀원 10명이 동시에 팀장에게 칭찬 1개씩 → 온도 +1.0, 평가 수 10 (하나도 안 사라짐)")
    void manyReviewersAtOnce() throws InterruptedException {
        List<Long> ids = completedTeam("many");
        Long projectId = ids.get(0);
        Long leader = ids.get(1);

        List<Runnable> tasks = new ArrayList<>();
        for (Long member : ids.subList(2, ids.size())) {
            tasks.add(() -> reviewService.write(member, projectId,
                    new ReviewCreateRequest(leader, Set.of(PraiseKeyword.FINISHES_TASKS), Set.of())));
        }

        assertThat(runTogether(tasks)).isEqualTo(THREADS);
        User result = userRepository.findById(leader).orElseThrow();
        assertThat(result.getTemperature()).isEqualByComparingTo("37.5");
        assertThat(result.getReviewCount()).isEqualTo(THREADS);
    }

    @Test
    @DisplayName("같은 평가가 동시에 10번 들어와도 1건만 저장되고 온도도 한 번만 바뀐다")
    void sameReviewAtOnce() throws InterruptedException {
        List<Long> ids = completedTeam("same");
        Long projectId = ids.get(0);
        Long leader = ids.get(1);
        Long reviewer = ids.get(2);

        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(() -> reviewService.write(reviewer, projectId,
                    new ReviewCreateRequest(leader, Set.of(PraiseKeyword.CLEAN_CODE), Set.of())));
        }

        assertThat(runTogether(tasks)).isEqualTo(1);
        assertThat(reviewRepository.existsByProject_IdAndReviewerIdAndRevieweeId(projectId, reviewer, leader)).isTrue();
        assertThat(reviewRepository.findRevieweeIds(projectId, reviewer)).hasSize(1);
        User result = userRepository.findById(leader).orElseThrow();
        assertThat(result.getTemperature()).isEqualByComparingTo("36.6");
        assertThat(result.getReviewCount()).isEqualTo(1);
    }
}
