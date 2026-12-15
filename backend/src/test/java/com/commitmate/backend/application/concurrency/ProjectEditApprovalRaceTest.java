package com.commitmate.backend.application.concurrency;

import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.application.ProjectApplicationsAdapter;
import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectManageService;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.project.dto.ProjectCreateRequest.RoleRequest;
import com.commitmate.backend.project.dto.ProjectCreateRequest.SkillRequest;
import com.commitmate.backend.project.dto.ProjectUpdateRequest;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.user.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * C-6 + B-6(#93): 팀장의 모집글 수정(정원 줄이기)과 다른 역할 승인이 동시에 들어올 때.
 *
 * <p>한 판: 팀장 포함 BACKEND 3자리(1/3) + FRONTEND 1자리(0/1). 검토 중 지원서는 FRONTEND 1개, BACKEND 1개.
 * <ul>
 *   <li>스레드 1: 팀장이 BACKEND 정원을 3 → 1로 줄인다 (BACKEND 꽉 참)</li>
 *   <li>스레드 2: FRONTEND 지원자를 승인한다 (FRONTEND 꽉 참)</li>
 * </ul>
 * 둘 다 성공하면 모든 역할이 찼으므로 프로젝트는 CLOSED, 남은 BACKEND 지원서는 REJECTED여야 한다.
 * 수정 쪽이 프로젝트 행을 잠그지 않으면 두 트랜잭션이 서로의 결과를 못 봐서 "다 찼는데 모집 중"이 된다.
 *
 * <p>DB는 {@link ApprovalConcurrencyTestBase}와 같다 (기본 H2, C6_DB_URL을 주면 MySQL).
 */
@Import({ProjectManageService.class, ProjectApplicationsAdapter.class})
@TestPropertySource(properties = "commitmate.approval.lock-mode=PESSIMISTIC")
@DisplayName("C-6 수정(정원 줄이기)과 승인 동시 요청")
// 부모(ApprovalConcurrencyTestBase)한테서 DB 설정·tx·저장소·applicationService를 물려받음
// → 이 파일엔 "수정+승인 동시" 시나리오만 있으면 됨
// @Import 2개: 부모가 안 띄우는 #93 수정 서비스(ProjectManageService)랑 그게 쓰는 지원서 처리기(Adapter)를 추가로 띄움
class ProjectEditApprovalRaceTest extends ApprovalConcurrencyTestBase {

    static final int EDIT_ROUNDS = 30;

    @Autowired ProjectManageService projectManageService;

    @Test
    @DisplayName("30판: 둘 다 성공하면 마감 누락·PENDING 남음 0")
    void editAndApproveTogether() throws Exception {
        int broken = 0;
        Map<String, Integer> outcomes = new TreeMap<>();
        for (int r = 0; r < EDIT_ROUNDS; r++) {
            int round = 2000 + r;
            LocalDate d = LocalDate.now(clock).plusDays(7);
            Long projectId = tx.execute(s -> {
                Project p = Project.builder().leaderId(LEADER).title("C6-edit-" + round).description("동시성")
                        .fields(Set.of(ProjectField.WEB)).deadline(d).startDate(d.plusDays(1)).endDate(d.plusDays(30))
                        .weeklyHours(10).timeSlots(Set.of(TimeSlot.WEEKEND)).build();
                p.addRole(SkillCategory.BACKEND, 3);    // 팀장 포함 → 1/3
                p.addRole(SkillCategory.FRONTEND, 1);   // 0/1
                Skill required = new Skill("Req-" + getClass().getSimpleName() + "-" + p.getTitle(), SkillCategory.BACKEND);
                em.persist(required);   // project_skill이 FK로 가리키므로 먼저 저장
                p.addSkill(required, true, 2);
                p.assignLeaderRole(SkillCategory.BACKEND);
                projectRepository.save(p);
                teamRepository.save(Team.createWithLeader(p, LEADER, SkillCategory.BACKEND, LocalDateTime.now(clock)));
                return p.getId();
            });
            Long requiredSkillId = tx.execute(s ->
                    projectRepository.findById(projectId).orElseThrow().getSkills().getFirst().getSkillId());
            List<Long> users = tx.execute(s -> {
                Skill java = new Skill("Java-edit-" + round, SkillCategory.BACKEND);
                em.persist(java);
                List<Long> ids = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    User u = new User("edit" + round + "-" + i + "@c6.test", "pw", "지원자" + i);
                    u.addSkill(java, 2);
                    em.persist(u);
                    ids.add(u.getId());
                }
                return ids;
            });
            Long frontend = applicationService.apply(users.get(0), projectId,
                    new ApplicationCreateRequest(SkillCategory.FRONTEND, "동기")).applicationId();
            Long waiting = applicationService.apply(users.get(1), projectId,
                    new ApplicationCreateRequest(SkillCategory.BACKEND, "동기")).applicationId();

            // 수정 요청: 다른 값은 그대로, BACKEND 정원만 3 → 1
            ProjectUpdateRequest shrink = new ProjectUpdateRequest("C6-edit-" + round, "동시성", Set.of(ProjectField.WEB),
                    d, d.plusDays(1), d.plusDays(30), 10, Set.of(TimeSlot.WEEKEND),
                    List.of(new RoleRequest(SkillCategory.BACKEND, 1), new RoleRequest(SkillCategory.FRONTEND, 1)),
                    List.of(new SkillRequest(requiredSkillId, true, 2)));

            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch start = new CountDownLatch(1);   // // 출발 신호. 두 스레드가 await()에서 기다리다가
            List<Callable<String>> jobs = List.of(
                    () -> { projectManageService.update(LEADER, projectId, shrink); return "EDIT_OK"; },
                    () -> { applicationService.approve(LEADER, frontend); return "APPROVE_OK"; });
            List<Future<String>> fs = new ArrayList<>();
            for (Callable<String> job : jobs) {
                fs.add(pool.submit(() -> {
                    start.await();
                    try {
                        return job.call();
                    } catch (Exception e) {
                        return e.getClass().getSimpleName();
                    }
                }));
            }
            start.countDown();      // 여기서 한 번에 출발 → 수정과 승인이 "동시에" 들어감
            for (Future<String> f : fs) outcomes.merge(f.get(30, TimeUnit.SECONDS), 1, Integer::sum);
            pool.shutdown();

            boolean bad = Boolean.TRUE.equals(tx.execute(s -> {
                Project p = projectRepository.findById(projectId).orElseThrow();
                ApplicationStatus w = applicationRepository.findById(waiting).orElseThrow().getStatus();
                return p.isAllRolesFull() && (p.getStatus() == ProjectStatus.RECRUITING || w == ApplicationStatus.PENDING);
            }));
            if (bad) broken++;
        }
        System.out.println("[C6] 수정(정원 줄이기)+승인 동시 30판: " + outcomes + " → 다 찼는데 모집 중/검토 중 남음 " + broken + "판");
        // 둘 다 30번 성공했는지도 확인: 한쪽이 에러로 튕기면 마감 누락이 안 생겨서 broken=0이 "가짜 통과"가 됨
        assertThat(outcomes.getOrDefault("EDIT_OK", 0)).isEqualTo(EDIT_ROUNDS);     // 수정 30번 다 성공
        assertThat(outcomes.getOrDefault("APPROVE_OK", 0)).isEqualTo(EDIT_ROUNDS);  // 승인 30번 다 성공
        assertThat(broken).isZero();    // 마감 누락 0판
    }
}
