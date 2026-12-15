package com.commitmate.backend.notification;

import com.commitmate.backend.application.Application;
import com.commitmate.backend.application.ApplicationService;
import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.application.ApprovalLocker;
import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.application.dto.ApplicationDecisionResponse;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.AsyncConfig;
import com.commitmate.backend.global.config.TimeConfig;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/**
 * 기획 약속 "알림 실패가 승인을 무효화하면 안 된다" (D-9).
 *
 * <p>실제 승인(ApplicationService.approve) → C-8 이벤트 → 알림 리스너(@Async) → 알림 저장까지 한 번에 돌리고,
 * 알림 DB 저장(NotificationRepository.save)만 일부러 실패시킨다. 승인 응답·지원서 상태·팀원 추가가 그대로인지 본다.
 *
 * <p>@Transactional(NOT_SUPPORTED): 커밋이 있어야 AFTER_COMMIT 리스너가 돈다 (C-8 ApplicationEventCommitTest와 같은 방식).
 * DB는 이 클래스 전용 H2(d9fail).
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:d9fail;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, TimeConfig.class, AsyncConfig.class,
        ProjectService.class, SkillService.class, TeamService.class, ApplicationService.class, ApprovalLocker.class,
        NotificationService.class, NotificationEventListener.class})
@DisplayName("알림 저장이 실패해도 승인은 유지 (D-9)")
class NotificationFailureKeepsApprovalTest {

    static final Long LEADER = 1000L;

    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired ApplicationService applicationService;
    @Autowired Clock clock;
    @MockitoSpyBean NotificationRepository notificationRepository;  // 진짜 저장소에 save만 실패하게 덮어씀

    @Test
    @DisplayName("알림 저장 실패 → 승인 응답 정상, 지원서 APPROVED, 팀원 추가 유지, 알림 0개")
    void approvalSurvivesNotificationFailure() {
        Long projectId = saveProject();
        Long applicantId = saveUser();
        Long applicationId = applicationService.apply(applicantId, projectId,
                new ApplicationCreateRequest(SkillCategory.BACKEND, "같이 해요")).applicationId();
        // 지원 알림까지 저장이 끝난 뒤에 실패를 걸어야, 승인 알림만 실패시킬 수 있다
        verify(notificationRepository, timeout(5_000)).save(any());

        willThrow(new DataAccessResourceFailureException("알림 DB 장애 (테스트)"))
                .given(notificationRepository).save(any());

        ApplicationDecisionResponse response = applicationService.approve(LEADER, applicationId);

        // 승인 알림 저장을 실제로 시도했고 실패했다 (지원 알림 1번 + 승인 알림 1번)
        verify(notificationRepository, timeout(5_000).times(2)).save(any());

        ApplicationStatus savedStatus = tx.execute(s -> em.find(Application.class, applicationId).getStatus());
        Boolean joined = tx.execute(s -> teamRepository.findByProjectId(projectId).orElseThrow().hasMember(applicantId));

        assertThat(response.status()).isEqualTo(ApplicationStatus.APPROVED);   // 승인 요청 성공
        assertThat(savedStatus).isEqualTo(ApplicationStatus.APPROVED);         // DB에도 승인 유지
        assertThat(joined).isTrue();                                           // 팀원 추가 유지
        assertThat(notificationRepository.findTop50ByRecipientIdOrderByIdDesc(applicantId))
                .isEmpty();                                                          // 승인 알림은 저장 안 됨
    }

    Long saveProject() {
        LocalDate d = LocalDate.now(clock).plusDays(7);
        return tx.execute(s -> {
            Project p = Project.builder().leaderId(LEADER).title("D9-fail").description("알림 실패")
                    .fields(Set.of(ProjectField.WEB)).deadline(d).startDate(d.plusDays(1)).endDate(d.plusDays(30))
                    .weeklyHours(10).timeSlots(Set.of(TimeSlot.WEEKEND)).build();
            p.addRole(SkillCategory.BACKEND, 2);    // 팀장 포함 1/2 → 빈자리 1
            p.addRole(SkillCategory.FRONTEND, 1);   // 남겨 둬서 승인해도 모집 마감(일괄 거절)이 일어나지 않게
            Skill required = new Skill("Req-D9-fail", SkillCategory.BACKEND);
            em.persist(required);                   // project_skill이 FK로 가리키므로 먼저 저장
            p.addSkill(required, true, 2);
            p.assignLeaderRole(SkillCategory.BACKEND);
            projectRepository.save(p);
            teamRepository.save(Team.createWithLeader(p, LEADER, SkillCategory.BACKEND, LocalDateTime.now(clock)));
            return p.getId();
        });
    }

    Long saveUser() {
        return tx.execute(s -> {
            Skill java = new Skill("Java-d9-fail", SkillCategory.BACKEND);
            em.persist(java);
            User user = new User("d9-fail@test.com", "encoded-password", "지원자");
            user.addSkill(java, 2);
            em.persist(user);
            return user.getId();
        });
    }
}
