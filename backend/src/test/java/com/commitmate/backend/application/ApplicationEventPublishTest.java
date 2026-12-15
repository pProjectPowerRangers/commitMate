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
import com.commitmate.backend.project.ProjectManageService;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.ProjectStatus;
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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * C-8 이벤트 발행 테스트: "어떤 일이 있을 때 어떤 이벤트가 몇 개, 어떤 값으로 나가나".
 *
 * <p>@RecordApplicationEvents: 테스트 동안 publishEvent로 나간 이벤트를 전부 모아 둔다 (커밋과 무관하게 발행 자체를 본다).
 * 커밋된 것만 리스너에 가는지(롤백이면 안 가는지)는 {@link ApplicationEventCommitTest}가 따로 확인한다.
 *
 * <p>프로젝트는 ApplicationDecisionServiceTest와 같다: 팀장(BACKEND) 포함 BACKEND 1/2, FRONTEND 0/1 → 빈자리 2개.
 */
@DataJpaTest
@RecordApplicationEvents
@Import({JpaAuditingConfig.class, TimeConfig.class, ProjectService.class, SkillService.class, TeamService.class,
        ApplicationService.class, ApprovalLocker.class, ProjectManageService.class, ProjectApplicationsAdapter.class})
@DisplayName("지원·승인·거절 이벤트 발행 (C-8)")
class ApplicationEventPublishTest {

    static final Long LEADER = 1000L;

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired ApplicationService applicationService;
    @Autowired ProjectManageService projectManageService;
    @Autowired ApplicationEvents events;    // 이 테스트 동안 발행된 이벤트 모음
    @Autowired Clock clock;

    Long projectId;
    Long backend1, backend2, frontend1;

    Skill java;   // 프로젝트 요구 기술이자 사용자 보유 기술

    @BeforeEach
    void setUp() {
        java = new Skill("Java", SkillCategory.BACKEND);
        em.persist(java);   // project_skill이 FK로 가리키므로 프로젝트보다 먼저 저장
        projectId = saveProjectWithTeam(LocalDate.now(clock).plusDays(7));
        backend1 = saveUser("b1@test.com", java);
        backend2 = saveUser("b2@test.com", java);
        frontend1 = saveUser("f1@test.com", java);
    }

    Long saveUser(String email, Skill skill) {
        User user = new User(email, "encoded-password", "테스트");
        user.addSkill(skill, 2);
        em.persist(user);
        return user.getId();
    }

    Long saveProjectWithTeam(LocalDate deadline) {
        Project project = Project.builder()
                .leaderId(LEADER)
                .title("CommitMate")
                .description("팀 빌딩 서비스")
                .fields(Set.of(ProjectField.WEB))
                .deadline(deadline)
                .startDate(deadline.plusDays(1))
                .endDate(deadline.plusDays(30))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(SkillCategory.BACKEND, 2);
        project.addRole(SkillCategory.FRONTEND, 1);
        project.addSkill(java, true, 2);
        project.assignLeaderRole(SkillCategory.BACKEND);
        projectRepository.save(project);
        teamRepository.save(Team.createWithLeader(project, LEADER, SkillCategory.BACKEND, LocalDateTime.now(clock)));
        return project.getId();
    }

    Long apply(Long userId, SkillCategory role) {
        return applicationService.apply(userId, projectId, new ApplicationCreateRequest(role, "같이 하고 싶어요"))
                .applicationId();
    }

    List<ApplicationSubmittedEvent> submitted() {
        return events.stream(ApplicationSubmittedEvent.class).toList();
    }

    List<ApplicationApprovedEvent> approved() {
        return events.stream(ApplicationApprovedEvent.class).toList();
    }

    List<ApplicationRejectedEvent> rejected() {
        return events.stream(ApplicationRejectedEvent.class).toList();
    }

    @Nested @DisplayName("지원 → 팀장에게")
    class Submit {

        @Test @DisplayName("새 지원: Submitted 1개, 받는 사람은 팀장, 역할은 한국어 이름")
        void submitted() {
            Long id = apply(backend1, SkillCategory.BACKEND);

            assertThat(ApplicationEventPublishTest.this.submitted())
                    .containsExactly(new ApplicationSubmittedEvent(id, LEADER, projectId, "CommitMate", "백엔드"));
        }

        @Test @DisplayName("취소 후 재지원: 같은 지원서 id로 Submitted가 한 번 더 (재지원도 알림), 취소 자체는 이벤트 없음")
        void reapply() {
            Long id = apply(backend1, SkillCategory.BACKEND);
            applicationService.cancel(backend1, id);
            // 취소는 발행 안 함: 세 종류를 다 세어도 첫 지원 1개뿐
            // (events.stream()은 record를 PayloadApplicationEvent로 감싼 채 주므로 종류별 stream(Class)로 센다)
            assertThat(ApplicationEventPublishTest.this.submitted().size() + approved().size() + rejected().size())
                    .isEqualTo(1);

            Long again = apply(backend1, SkillCategory.FRONTEND);

            assertThat(again).isEqualTo(id);
            assertThat(ApplicationEventPublishTest.this.submitted()).extracting(ApplicationSubmittedEvent::roleLabel)
                    .containsExactly("백엔드", "프론트엔드");
        }

        @Test @DisplayName("지원이 실패하면(이미 지원 409) 이벤트도 없다")
        void failedApplyPublishesNothing() {
            apply(backend1, SkillCategory.BACKEND);

            assertThatThrownBy(() -> apply(backend1, SkillCategory.BACKEND)).isInstanceOf(ApplyException.class);

            assertThat(ApplicationEventPublishTest.this.submitted()).hasSize(1);
        }
    }

    @Nested @DisplayName("승인·거절 → 지원자에게")
    class Decide {

        @Test @DisplayName("승인: Approved 1개 (재시도 구조여도 한 번), 거절 이벤트 없음")
        void approve() {
            Long id = apply(backend1, SkillCategory.BACKEND);

            applicationService.approve(LEADER, id);

            assertThat(approved()).containsExactly(new ApplicationApprovedEvent(id, backend1, projectId, "CommitMate"));
            assertThat(rejected()).isEmpty();
        }

        @Test @DisplayName("직접 거절: Rejected 1개, bulkRejected = false")
        void reject() {
            Long id = apply(backend1, SkillCategory.BACKEND);

            applicationService.reject(LEADER, id);

            assertThat(rejected())
                    .containsExactly(new ApplicationRejectedEvent(id, backend1, projectId, "CommitMate", false));
        }

        @Test @DisplayName("승인이 실패하면(정원 참 409) Approved도 없다")
        void failedApprovePublishesNothing() {
            Long b1 = apply(backend1, SkillCategory.BACKEND);
            Long b2 = apply(backend2, SkillCategory.BACKEND);
            applicationService.approve(LEADER, b1);     // BACKEND 2/2

            assertThatThrownBy(() -> applicationService.approve(LEADER, b2)).isInstanceOf(RuntimeException.class);

            assertThat(approved()).extracting(ApplicationApprovedEvent::applicationId).containsExactly(b1);
        }
    }

    @Nested @DisplayName("모집 마감에 따른 일괄 거절 (bulkRejected = true)")
    class Bulk {

        @Test @DisplayName("마지막 자리 승인: Approved 1 + 남은 지원서마다 Rejected(bulk) 1")
        void lastSeat() {
            Long b1 = apply(backend1, SkillCategory.BACKEND);
            Long b2 = apply(backend2, SkillCategory.BACKEND);
            Long f1 = apply(frontend1, SkillCategory.FRONTEND);
            applicationService.approve(LEADER, f1);

            applicationService.approve(LEADER, b1);     // 모든 역할 참 → 마감, b2 자동 거절

            assertThat(approved()).extracting(ApplicationApprovedEvent::applicationId).containsExactly(f1, b1);
            assertThat(rejected())
                    .containsExactly(new ApplicationRejectedEvent(b2, backend2, projectId, "CommitMate", true));
        }

        @Test @DisplayName("팀장이 직접 마감(ProjectManageService.changeStatus): 검토 중 2명에게 Rejected(bulk) 2개")
        void manualClose() {
            Long b1 = apply(backend1, SkillCategory.BACKEND);
            Long f1 = apply(frontend1, SkillCategory.FRONTEND);

            projectManageService.changeStatus(LEADER, projectId, ProjectStatus.CLOSED);

            assertThat(rejected()).extracting(ApplicationRejectedEvent::applicationId).containsExactlyInAnyOrder(b1, f1);
            assertThat(rejected()).allMatch(ApplicationRejectedEvent::bulkRejected);
        }

        @Test @DisplayName("자정 자동 마감(closeExpiredProjects): 마감일 지난 프로젝트의 검토 중 지원서마다 Rejected(bulk)")
        void autoClose() {
            // 지원은 마감일 전에만 되므로, 마감일이 어제인 프로젝트에는 지원서를 직접 만들어 넣는다
            Long expired = saveProjectWithTeam(LocalDate.now(clock).minusDays(1));
            Project project = projectRepository.findById(expired).orElseThrow();
            Application app = Application.submit(project, project.findRole(SkillCategory.FRONTEND).orElseThrow(),
                    frontend1, "같이 하고 싶어요", LocalDateTime.now(clock));
            em.persist(app);

            projectManageService.closeExpiredProjects();

            assertThat(rejected())
                    .containsExactly(new ApplicationRejectedEvent(app.getId(), frontend1, expired, "CommitMate", true));
        }

        @Test @DisplayName("검토 중 지원서가 없으면 마감해도 거절 이벤트 0개")
        void noPending() {
            projectManageService.changeStatus(LEADER, projectId, ProjectStatus.CLOSED);

            assertThat(rejected()).isEmpty();
        }
    }
}
