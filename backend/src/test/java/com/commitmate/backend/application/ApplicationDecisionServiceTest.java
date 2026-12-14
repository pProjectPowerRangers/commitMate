package com.commitmate.backend.application;

import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.application.dto.ApplicationDecisionResponse;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.*;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.team.TeamErrorCode;
import com.commitmate.backend.team.TeamException;
import com.commitmate.backend.team.TeamMember;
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

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;

/**
 * 승인·거절 서비스 테스트 (C-3). ApplicationServiceTest(C-2)와 같은 방식: H2 + 진짜 저장소.
 *
 * <p>프로젝트: 팀장(BACKEND) 포함 BACKEND 2자리·FRONTEND 1자리 → 처음엔 BACKEND 1/2, FRONTEND 0/1.
 * 남은 자리는 2개라서, 두 명을 승인하면 모집이 마감된다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TimeConfig.class, ProjectService.class, SkillService.class, TeamService.class, ApplicationService.class, ApprovalLocker.class})
@DisplayName("지원 승인·거절 서비스 (C-3)")
class ApplicationDecisionServiceTest {

    static final Long LEADER = 1000L;   // 사용자 행이 없는 팀장 id (C-2 테스트와 같은 방식)

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired ApplicationRepository applicationRepository;
    @Autowired ApplicationService applicationService;
    @Autowired Clock clock;

    Long projectId;
    Long backend1, backend2, frontend1;     // 지원자 세 명

    Skill java;   // 프로젝트 요구 기술이자 사용자 보유 기술

    @BeforeEach
    void setUp() {
        java = new Skill("Java", SkillCategory.BACKEND);
        em.persist(java);   // project_skill이 FK로 가리키므로 프로젝트보다 먼저 저장
        projectId = saveProjectWithTeam();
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

    /** 실제 등록(ProjectService.create)처럼 프로젝트와 팀(팀장 포함)을 같이 저장한다 */
    Long saveProjectWithTeam() {
        LocalDate deadline = LocalDate.now(clock).plusDays(7);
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

    /** C-2 지원 API로 지원서를 만든다 (실제 흐름 그대로) */
    Long apply(Long userId, SkillCategory role) {
        return applicationService.apply(userId, projectId, new ApplicationCreateRequest(role, "같이 하고 싶어요"))
                .applicationId();
    }

    /** flush·clear 후 DB에서 다시 읽는다 → 정말 저장됐는지 확인 */
    void flushAndClear() {
        em.flush();
        em.clear();
    }

    Application application(Long id) {
        return applicationRepository.findById(id).orElseThrow();
    }

    Project project() {
        return projectRepository.findById(projectId).orElseThrow();
    }

    @Nested @DisplayName("승인")
    class Approve {

        @Test @DisplayName("성공: APPROVED, 역할 충원 수 +1, 팀원으로 추가된다")
        void success() {
            Long id = apply(backend1, SkillCategory.BACKEND);

            ApplicationDecisionResponse res = applicationService.approve(LEADER, id);

            assertThat(res.status()).isEqualTo(ApplicationStatus.APPROVED);
            assertThat(res.projectStatus()).isEqualTo(ProjectStatus.RECRUITING);    // FRONTEND가 아직 비어 있음
            assertThat(res.autoRejectedCount()).isZero();

            flushAndClear();
            assertThat(application(id).getStatus()).isEqualTo(ApplicationStatus.APPROVED);
            assertThat(project().findRole(SkillCategory.BACKEND).orElseThrow().getFilled()).isEqualTo(2);
            Team team = teamRepository.findByProjectId(projectId).orElseThrow();
            assertThat(team.getMembers()).extracting(TeamMember::getUserId).containsExactlyInAnyOrder(LEADER, backend1);
            TeamMember joined = team.getMembers().stream().filter(m -> m.getUserId().equals(backend1)).findFirst().orElseThrow();
            assertThat(joined.getRole()).isEqualTo(SkillCategory.BACKEND);
            assertThat(joined.isLeader()).isFalse();
        }

        @Test @DisplayName("마지막 자리를 채우면 모집 마감 + 남은 검토 중 지원서는 자동 거절")
        void lastSeatClosesProject() {
            Long b1 = apply(backend1, SkillCategory.BACKEND);
            Long b2 = apply(backend2, SkillCategory.BACKEND);   // BACKEND 남은 1자리에 두 명 지원
            Long f1 = apply(frontend1, SkillCategory.FRONTEND);

            applicationService.approve(LEADER, f1);             // FRONTEND 1/1 → 아직 BACKEND가 남아서 모집 중
            ApplicationDecisionResponse res = applicationService.approve(LEADER, b1);  // BACKEND 2/2 → 전부 참

            assertThat(res.projectStatus()).isEqualTo(ProjectStatus.CLOSED);
            assertThat(res.autoRejectedCount()).isEqualTo(1);   // b2

            flushAndClear();
            assertThat(project().getStatus()).isEqualTo(ProjectStatus.CLOSED);
            assertThat(application(b2).getStatus()).isEqualTo(ApplicationStatus.REJECTED);
            assertThat(application(b1).getStatus()).isEqualTo(ApplicationStatus.APPROVED);  // 방금 승인한 건 그대로
            assertThat(application(f1).getStatus()).isEqualTo(ApplicationStatus.APPROVED);
        }

        @Test @DisplayName("한 역할만 차면 모집은 계속된다 (그 역할 검토 중 지원서도 그대로 PENDING)")
        void oneRoleFullKeepsRecruiting() {
            Long b1 = apply(backend1, SkillCategory.BACKEND);
            Long b2 = apply(backend2, SkillCategory.BACKEND);

            ApplicationDecisionResponse res = applicationService.approve(LEADER, b1);   // BACKEND 2/2, FRONTEND 0/1

            assertThat(res.projectStatus()).isEqualTo(ProjectStatus.RECRUITING);
            flushAndClear();
            assertThat(application(b2).getStatus()).isEqualTo(ApplicationStatus.PENDING);
        }

        @Test @DisplayName("정원이 찬 역할의 지원서 승인 → PROJECT_008 ROLE_FULL (409), 아무것도 안 바뀜")
        void roleFull() {
            Long b1 = apply(backend1, SkillCategory.BACKEND);
            Long b2 = apply(backend2, SkillCategory.BACKEND);
            applicationService.approve(LEADER, b1);             // BACKEND 2/2

            assertThatThrownBy(() -> applicationService.approve(LEADER, b2))
                    .isInstanceOf(ProjectException.class)
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.ROLE_FULL);
            assertThat(application(b2).getStatus()).isEqualTo(ApplicationStatus.PENDING);
        }

        @Test @DisplayName("팀장이 아니면 → APPLY_014 NOT_LEADER (403)")
        void notLeader() {
            Long id = apply(backend1, SkillCategory.BACKEND);

            assertThatThrownBy(() -> applicationService.approve(backend2, id))
                    .isInstanceOf(ApplyException.class)
                    .extracting("errorCode").isEqualTo(ApplyErrorCode.NOT_LEADER);
        }

        @Test @DisplayName("지원자 본인도 자기 지원서를 승인할 수 없다 → NOT_LEADER (403)")
        void applicantCannotApproveSelf() {
            Long id = apply(backend1, SkillCategory.BACKEND);

            assertThatThrownBy(() -> applicationService.approve(backend1, id))
                    .isInstanceOf(ApplyException.class)
                    .extracting("errorCode").isEqualTo(ApplyErrorCode.NOT_LEADER);
        }

        @Test @DisplayName("없는 지원서 → APPLY_001 (404)")
        void notFound() {
            assertThatThrownBy(() -> applicationService.approve(LEADER, 9999L))
                    .isInstanceOf(ApplyException.class)
                    .extracting("errorCode").isEqualTo(ApplyErrorCode.APPLICATION_NOT_FOUND);
        }

        @Test @DisplayName("이미 처리된 지원서(취소됨) → InvalidApplicationStateException (APPLY_008 409)")
        void notPending() {
            Long id = apply(backend1, SkillCategory.BACKEND);
            applicationService.cancel(backend1, id);

            assertThatThrownBy(() -> applicationService.approve(LEADER, id))
                    .isInstanceOf(InvalidApplicationStateException.class);
            flushAndClear();
            assertThat(project().findRole(SkillCategory.BACKEND).orElseThrow().getFilled()).isEqualTo(1);  // 충원 수 그대로
        }

        @Test @DisplayName("같은 지원서를 두 번 승인 → 두 번째는 APPLY_008 (409)")
        void approveTwice() {
            Long id = apply(backend1, SkillCategory.BACKEND);
            applicationService.approve(LEADER, id);

            assertThatThrownBy(() -> applicationService.approve(LEADER, id))
                    .isInstanceOf(InvalidApplicationStateException.class);
        }

        @Test @DisplayName("모집 중이 아닌 프로젝트 → APPLY_003 PROJECT_NOT_RECRUITING (409)")
        void projectNotRecruiting() {
            Long id = apply(backend1, SkillCategory.BACKEND);
            project().close();      // 마감일 경과 등으로 먼저 마감됨 (2주차 @Scheduled 상황)

            assertThatThrownBy(() -> applicationService.approve(LEADER, id))
                    .isInstanceOf(ApplyException.class)
                    .extracting("errorCode").isEqualTo(ApplyErrorCode.PROJECT_NOT_RECRUITING);
        }

        @Test @DisplayName("이미 팀원인 사람 → TEAM_001 (409)")
        void alreadyMember() {
            Long id = apply(backend1, SkillCategory.BACKEND);
            // 데이터가 꼬여서 지원자가 이미 팀원으로 들어가 있는 상황을 직접 만든다
            teamRepository.findByProjectId(projectId).orElseThrow()
                    .addMember(backend1, SkillCategory.BACKEND, LocalDateTime.now(clock));

            assertThatThrownBy(() -> applicationService.approve(LEADER, id))
                    .isInstanceOf(TeamException.class)
                    .extracting("errorCode").isEqualTo(TeamErrorCode.ALREADY_MEMBER);
        }
    }

    @Nested @DisplayName("거절")
    class Reject {

        @Test @DisplayName("성공: REJECTED, 충원 수·팀은 그대로")
        void success() {
            Long id = apply(backend1, SkillCategory.BACKEND);

            ApplicationDecisionResponse res = applicationService.reject(LEADER, id);

            assertThat(res.status()).isEqualTo(ApplicationStatus.REJECTED);
            assertThat(res.autoRejectedCount()).isZero();
            flushAndClear();
            assertThat(application(id).getStatus()).isEqualTo(ApplicationStatus.REJECTED);
            assertThat(project().findRole(SkillCategory.BACKEND).orElseThrow().getFilled()).isEqualTo(1);
            assertThat(teamRepository.findByProjectId(projectId).orElseThrow().getMembers()).hasSize(1);  // 팀장만
        }

        @Test @DisplayName("거절된 사람은 다시 지원할 수 없다 → APPLY_006")
        void cannotReapplyAfterReject() {
            Long id = apply(backend1, SkillCategory.BACKEND);
            applicationService.reject(LEADER, id);

            assertThatThrownBy(() -> apply(backend1, SkillCategory.BACKEND))
                    .isInstanceOf(ApplyException.class)
                    .extracting("errorCode").isEqualTo(ApplyErrorCode.REJECTED_BEFORE);
        }

        @Test @DisplayName("팀장이 아니면 → APPLY_014 (403)")
        void notLeader() {
            Long id = apply(backend1, SkillCategory.BACKEND);

            assertThatThrownBy(() -> applicationService.reject(backend2, id))
                    .isInstanceOf(ApplyException.class)
                    .extracting("errorCode").isEqualTo(ApplyErrorCode.NOT_LEADER);
        }

        @Test @DisplayName("승인된 지원서는 거절할 수 없다 → APPLY_008 (409)")
        void alreadyApproved() {
            Long id = apply(backend1, SkillCategory.BACKEND);
            applicationService.approve(LEADER, id);

            assertThatThrownBy(() -> applicationService.reject(LEADER, id))
                    .isInstanceOf(InvalidApplicationStateException.class);
        }

        @Test @DisplayName("모집이 마감된 뒤에도 거절은 할 수 있다")
        void rejectAfterClosed() {
            Long id = apply(backend1, SkillCategory.BACKEND);
            project().close();

            assertThat(applicationService.reject(LEADER, id).status()).isEqualTo(ApplicationStatus.REJECTED);
        }
    }
}
