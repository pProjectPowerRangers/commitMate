package com.commitmate.backend.application;

import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.application.event.ApplicationApprovedEvent;
import com.commitmate.backend.application.event.ApplicationRejectedEvent;
import com.commitmate.backend.application.event.ApplicationSubmittedEvent;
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
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * C-8 완료 기준 "롤백된 승인에는 이벤트가 처리되지 않음".
 *
 * <p>알림 리스너(D-9)와 같은 모양의 테스트용 리스너({@code @TransactionalEventListener(AFTER_COMMIT)})를 띄우고,
 * 커밋됐을 때만 받는지 본다.
 *
 * <p>@Transactional(NOT_SUPPORTED): 다른 서비스 테스트처럼 테스트 전체를 트랜잭션 하나로 묶으면
 * 끝에 롤백만 되고 커밋이 한 번도 없어서 AFTER_COMMIT 리스너가 아예 안 돈다.
 * 그래서 실제 요청처럼 트랜잭션 없이 서비스를 부르고, 준비 데이터는 TransactionTemplate으로 직접 커밋한다.
 * 테스트마다 새 프로젝트·새 사용자를 만들어서 서로 영향이 없다 (DB는 이 클래스 전용 H2 c8).
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:c8;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, TimeConfig.class, ProjectService.class, SkillService.class, TeamService.class,
        ApplicationService.class, ApprovalLocker.class, ApplicationEventCommitTest.CommittedEvents.class})
@DisplayName("C-8 커밋된 것만 리스너에 도착 (AFTER_COMMIT)")
class ApplicationEventCommitTest {

    static final Long LEADER = 1000L;
    static final AtomicInteger SEQ = new AtomicInteger();    // 테스트마다 이메일·기술 이름이 겹치지 않게

    /** 알림 리스너와 같은 단계(AFTER_COMMIT)에서 이벤트를 받아 모아 두는 테스트용 리스너 */
    static class CommittedEvents {     // @Import로 빈 등록
        final List<Object> received = new CopyOnWriteArrayList<>();

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        public void onSubmitted(ApplicationSubmittedEvent event) {
            received.add(event);
        }

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        public void onApproved(ApplicationApprovedEvent event) {
            received.add(event);
        }

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        public void onRejected(ApplicationRejectedEvent event) {
            received.add(event);
        }
    }

    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired ApplicationService applicationService;
    @Autowired CommittedEvents listener;
    @Autowired Clock clock;

    Long projectId;
    Long user1, user2;

    @BeforeEach
    void setUp() {
        int n = SEQ.incrementAndGet();
        LocalDate d = LocalDate.now(clock).plusDays(7);
        projectId = tx.execute(s -> {
            Project p = Project.builder().leaderId(LEADER).title("C8-" + n).description("이벤트")
                    .fields(Set.of(ProjectField.WEB)).deadline(d).startDate(d.plusDays(1)).endDate(d.plusDays(30))
                    .weeklyHours(10).timeSlots(Set.of(TimeSlot.WEEKEND)).build();
            p.addRole(SkillCategory.BACKEND, 2);    // 팀장 포함 1/2 → 빈자리 1
            p.addRole(SkillCategory.FRONTEND, 1);   // 0/1 → 마지막 자리 승인으로 마감되지 않게 남겨 둠
            Skill required = new Skill("Req-" + p.getTitle(), SkillCategory.BACKEND);
            em.persist(required);   // project_skill이 FK로 가리키므로 먼저 저장
            p.addSkill(required, true, 2);
            p.assignLeaderRole(SkillCategory.BACKEND);
            projectRepository.save(p);
            teamRepository.save(Team.createWithLeader(p, LEADER, SkillCategory.BACKEND, LocalDateTime.now(clock)));
            return p.getId();
        });
        user1 = saveUser("c8-a-" + n + "@test.com", n);
        user2 = saveUser("c8-b-" + n + "@test.com", n);
        listener.received.clear();
    }

    Long saveUser(String email, int n) {
        return tx.execute(s -> {
            Skill java = new Skill("Java-c8-" + email, SkillCategory.BACKEND);
            em.persist(java);
            User user = new User(email, "encoded-password", "테스트" + n);
            user.addSkill(java, 2);
            em.persist(user);
            return user.getId();
        });
    }

    Long apply(Long userId) {
        return applicationService.apply(userId, projectId, new ApplicationCreateRequest(SkillCategory.BACKEND, "같이 해요"))
                .applicationId();
    }

    @Test
    @DisplayName("실제 요청처럼 트랜잭션 없이 approve() → approveOnce 트랜잭션 커밋 → 리스너가 Approved 1개 받음")
    void committedApprovalIsDelivered() {
        Long id = apply(user1);
        listener.received.clear();      // 지원 이벤트는 여기서 안 봄

        applicationService.approve(LEADER, id);

        assertThat(listener.received).containsExactly(
                new ApplicationApprovedEvent(id, user1, projectId, "C8-" + SEQ.get()));
    }

    @Test
    @DisplayName("승인은 됐지만 바깥 트랜잭션이 롤백 → 리스너는 아무것도 못 받음")
    void rolledBackApprovalIsNotDelivered() {
        Long id = apply(user1);
        listener.received.clear();

        // approve()는 SUPPORTS, approveOnce의 TransactionTemplate은 REQUIRED라 바깥 트랜잭션에 합류한다
        // → 승인 코드는 끝까지 돌고 publishEvent도 불리지만, 바깥이 롤백되니 커밋이 없다
        tx.executeWithoutResult(status -> {
            applicationService.approve(LEADER, id);
            status.setRollbackOnly();
        });

        assertThat(listener.received).isEmpty();
        ApplicationStatus status = tx.execute(s -> em.find(Application.class, id).getStatus());
        assertThat(status).isEqualTo(ApplicationStatus.PENDING);     // 승인도 같이 롤백됨
    }

    @Test
    @DisplayName("승인 도중 예외(정원 참 409)로 롤백 → 리스너는 아무것도 못 받음")
    void failedApprovalIsNotDelivered() {
        Long first = apply(user1);
        Long second = apply(user2);
        applicationService.approve(LEADER, first);  // BACKEND 2/2
        listener.received.clear();

        assertThatThrownBy(() -> applicationService.approve(LEADER, second)).isInstanceOf(ProjectException.class);

        assertThat(listener.received).isEmpty();
    }

    @Test
    @DisplayName("지원이 커밋되면 Submitted 1개, 롤백되면 0개")
    void submittedOnlyWhenCommitted() {
        tx.executeWithoutResult(status -> {
            apply(user1);
            status.setRollbackOnly();
        });
        assertThat(listener.received).isEmpty();

        Long id = apply(user2);
        assertThat(listener.received).containsExactly(
                new ApplicationSubmittedEvent(id, LEADER, projectId, "C8-" + SEQ.get(), "백엔드"));
    }

    @Test
    @DisplayName("팀장이 직접 거절하고 커밋되면 Rejected(bulkRejected=false) 1개, 롤백되면 0개")
    void rejectedOnlyWhenCommitted() {
        Long first = apply(user1);
        Long second = apply(user2);
        listener.received.clear();

        // reject()는 @Transactional(REQUIRED)이라 바깥 트랜잭션에 합류 → 바깥이 롤백되면 거절도 커밋되지 않는다
        tx.executeWithoutResult(status -> {
            applicationService.reject(LEADER, first);
            status.setRollbackOnly();
        });
        assertThat(listener.received).isEmpty();

        applicationService.reject(LEADER, second);
        assertThat(listener.received).containsExactly(
                new ApplicationRejectedEvent(second, user2, projectId, "C8-" + SEQ.get(), false));
    }
}
