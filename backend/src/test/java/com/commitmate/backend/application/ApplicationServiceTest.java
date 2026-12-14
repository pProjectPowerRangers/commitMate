package com.commitmate.backend.application;

import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.application.dto.ApplicationResponse;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.*;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.skill.Skill;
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
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;

/**
 * 지원하기·취소 서비스 테스트. @DataJpaTest가 H2(내장 DB)를 띄워서 MySQL 없이 돈다.
 * 실제 DB 유니크 제약까지 확인하려고 Mockito 대신 진짜 저장소를 쓴다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TimeConfig.class, ProjectService.class, SkillService.class, TeamService.class, ApplicationService.class, ApprovalLocker.class})
@DisplayName("지원하기·취소 서비스 (C-2)")
class ApplicationServiceTest {

    static final Long LEADER = 1000L; // 사용자 행이 없는 팀장 id (저장된 사용자 id와 안 겹치게 크게)

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired ApplicationRepository applicationRepository;
    @Autowired ApplicationService applicationService;
    @Autowired Clock clock;  // 서비스와 같은 서울 시간 Clock. "오늘"을 서비스와 똑같이 계산하려고

    Long projectId;
    Long applicant;  // 기술 1개 가진 지원자
    Long other;      // 다른 사용자 (남의 지원서 취소용)
    Long noSkillUser;

    Skill java;   // 프로젝트 요구 기술이자 사용자 보유 기술

    @BeforeEach
    void setUp() {
        java = new Skill("Java", SkillCategory.BACKEND);
        em.persist(java);   // project_skill이 FK로 가리키므로 프로젝트보다 먼저 저장
        projectId = saveProject(LocalDate.now(clock).plusDays(7));
        applicant = saveUser("applicant@test.com", java);
        other = saveUser("other@test.com", java);
        noSkillUser = saveUser("noskill@test.com", null);
    }

    /** 사용자 저장. skill이 null이면 보유 기술 0개 */
    Long saveUser(String email, Skill skill) {
        User user = new User(email, "encoded-password", "테스트");
        if (skill != null) {
            user.addSkill(skill, 2);
        }
        em.persist(user); // skills는 cascade로 같이 저장
        return user.getId();
    }

    /** 팀장 1번이 만든, BACKEND 2명·FRONTEND 1명을 모집하는 프로젝트 */
    Long saveProject(LocalDate deadline) {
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
        return projectRepository.save(project).getId();
    }

    static ApplicationCreateRequest request(SkillCategory role, String motivation) {
        return new ApplicationCreateRequest(role, motivation);
    }

    /** flush·clear 후 DB에서 다시 읽는다 → "진짜 저장됐는지" 확인 */
    Application reload(Long applicationId) {
        em.flush();
        em.clear();
        return applicationRepository.findById(applicationId).orElseThrow();
    }

    @Nested @DisplayName("지원하기")
    class Apply {

        @Test @DisplayName("성공: PENDING으로 저장되고 역할 이름이 응답에 담긴다")
        void success() {
            ApplicationResponse res = applicationService.apply(applicant, projectId,
                    request(SkillCategory.FRONTEND, "React 해 봤어요"));

            assertThat(res.status()).isEqualTo(ApplicationStatus.PENDING);
            assertThat(res.role()).isEqualTo(SkillCategory.FRONTEND);
            Application saved = reload(res.applicationId());
            assertThat(saved.getApplicantId()).isEqualTo(applicant);
            assertThat(saved.getProject().getId()).isEqualTo(projectId);   // @ManyToOne으로 저장됨
            assertThat(saved.getRole().getRole()).isEqualTo(SkillCategory.FRONTEND);
            assertThat(saved.getMotivation()).isEqualTo("React 해 봤어요");
        }

        @Test @DisplayName("정원이 찬 역할에도 지원할 수 있다 (\"정원 초과\" 배지만 붙음)")
        void fullRoleAllowed() {
            Project project = projectRepository.findById(projectId).orElseThrow();
            project.findRole(SkillCategory.FRONTEND).orElseThrow().increaseFilled(); // 1/1 꽉 참

            assertThatCode(() -> applicationService.apply(applicant, projectId, request(SkillCategory.FRONTEND, "동기")))
                    .doesNotThrowAnyException();
        }

        @Test @DisplayName("없는 프로젝트 → PROJECT_NOT_FOUND (404)")
        void projectNotFound() {
            assertThatThrownBy(() -> applicationService.apply(applicant, 999L, request(SkillCategory.BACKEND, "동기")))
                    .isInstanceOf(ProjectException.class)
                    .extracting("errorCode").isEqualTo(ProjectErrorCode.PROJECT_NOT_FOUND);
        }

        @Test @DisplayName("내 프로젝트 → OWN_PROJECT (400)")
        void ownProject() {
            assertApplyFails(LEADER, projectId, SkillCategory.BACKEND, ApplyErrorCode.OWN_PROJECT);
        }

        @Test @DisplayName("마감일이 지난 프로젝트 → PROJECT_NOT_RECRUITING (409)")
        void deadlinePassed() {
            Long closedId = saveProject(LocalDate.now(clock).minusDays(1));
            assertApplyFails(applicant, closedId, SkillCategory.BACKEND, ApplyErrorCode.PROJECT_NOT_RECRUITING);
        }

        @Test @DisplayName("마감일 당일은 지원 가능")
        void deadlineToday() {
            Long todayId = saveProject(LocalDate.now(clock));
            assertThatCode(() -> applicationService.apply(applicant, todayId, request(SkillCategory.BACKEND, "동기")))
                    .doesNotThrowAnyException();
        }

        @Test @DisplayName("모집하지 않는 역할 → ROLE_NOT_RECRUITED (400)")
        void roleNotRecruited() {
            assertApplyFails(applicant, projectId, SkillCategory.DEVOPS, ApplyErrorCode.ROLE_NOT_RECRUITED);
        }

        @Test @DisplayName("보유 기술 0개 → NO_SKILLS (400)")
        void noSkills() {
            assertApplyFails(noSkillUser, projectId, SkillCategory.BACKEND, ApplyErrorCode.NO_SKILLS);
        }

        @Test @DisplayName("없는 사용자 → APPLICANT_NOT_FOUND (404)")
        void unknownUser() {
            assertApplyFails(9999L, projectId, SkillCategory.BACKEND, ApplyErrorCode.APPLICANT_NOT_FOUND);
        }

        @Test @DisplayName("검토 중인데 또 지원 → ALREADY_APPLIED (409)")
        void duplicate() {
            applicationService.apply(applicant, projectId, request(SkillCategory.BACKEND, "첫 지원"));
            assertApplyFails(applicant, projectId, SkillCategory.FRONTEND, ApplyErrorCode.ALREADY_APPLIED);
        }

        @Test @DisplayName("거절된 뒤 다시 지원 → REJECTED_BEFORE (409)")
        void afterReject() {
            Long id = applicationService.apply(applicant, projectId, request(SkillCategory.BACKEND, "첫 지원")).applicationId();
            applicationRepository.findById(id).orElseThrow().reject();

            assertApplyFails(applicant, projectId, SkillCategory.BACKEND, ApplyErrorCode.REJECTED_BEFORE);
        }

        @Test @DisplayName("취소 후 재지원: 새 행이 아니라 같은 행이 PENDING으로 돌아오고 역할·동기가 바뀐다")
        void reapplyAfterCancel() {
            Long firstId = applicationService.apply(applicant, projectId, request(SkillCategory.BACKEND, "첫 지원")).applicationId();
            applicationService.cancel(applicant, firstId);

            ApplicationResponse again = applicationService.apply(applicant, projectId, request(SkillCategory.FRONTEND, "다시 지원"));

            assertThat(again.applicationId()).isEqualTo(firstId);
            assertThat(again.role()).isEqualTo(SkillCategory.FRONTEND);
            Application saved = reload(firstId);
            assertThat(saved.getStatus()).isEqualTo(ApplicationStatus.PENDING);
            assertThat(saved.getMotivation()).isEqualTo("다시 지원");
            assertThat(applicationRepository.count()).isEqualTo(1);
        }

        @Test @DisplayName("동기 501자 → INVALID_MOTIVATION (400)")
        void motivationTooLong() {
            assertThatThrownBy(() ->
                    applicationService.apply(applicant, projectId, request(SkillCategory.BACKEND, "가".repeat(501))))
                    .isInstanceOf(ApplyException.class)
                    .extracting("errorCode").isEqualTo(ApplyErrorCode.INVALID_MOTIVATION);
        }

        void assertApplyFails(Long userId, Long projectId, SkillCategory role, ApplyErrorCode expected) {
            assertThatThrownBy(() -> applicationService.apply(userId, projectId, request(role, "동기")))
                    .isInstanceOf(ApplyException.class)
                    .extracting("errorCode").isEqualTo(expected);
        }
    }

    @Nested @DisplayName("지원 취소")
    class Cancel {

        @Test @DisplayName("성공: 행은 남고 상태만 CANCELED")
        void success() {
            Long id = applicationService.apply(applicant, projectId, request(SkillCategory.BACKEND, "동기")).applicationId();

            applicationService.cancel(applicant, id);

            assertThat(reload(id).getStatus()).isEqualTo(ApplicationStatus.CANCELED);
        }

        @Test @DisplayName("없는 지원서 → APPLICATION_NOT_FOUND (404)")
        void notFound() {
            assertThatThrownBy(() -> applicationService.cancel(applicant, 999L))
                    .isInstanceOf(ApplyException.class)
                    .extracting("errorCode").isEqualTo(ApplyErrorCode.APPLICATION_NOT_FOUND);
        }

        @Test @DisplayName("남의 지원서 → NOT_APPLICANT (403)")
        void notMine() {
            Long id = applicationService.apply(applicant, projectId, request(SkillCategory.BACKEND, "동기")).applicationId();

            assertThatThrownBy(() -> applicationService.cancel(other, id))
                    .isInstanceOf(ApplyException.class)
                    .extracting("errorCode").isEqualTo(ApplyErrorCode.NOT_APPLICANT);
        }

        @Test @DisplayName("이미 취소한 지원서를 또 취소 → InvalidApplicationStateException (409)")
        void twice() {
            Long id = applicationService.apply(applicant, projectId, request(SkillCategory.BACKEND, "동기")).applicationId();
            applicationService.cancel(applicant, id);

            assertThatThrownBy(() -> applicationService.cancel(applicant, id))
                    .isInstanceOf(InvalidApplicationStateException.class);
        }
    }

    @Test
    @DisplayName("DB 유니크: 서비스 검사를 건너뛰고 같은 (프로젝트, 지원자)를 두 번 넣으면 DB가 막는다")
    void uniqueConstraint() {
        LocalDateTime now = LocalDateTime.now();
        Project project = projectRepository.findById(projectId).orElseThrow();
        ProjectRole role = project.findRole(SkillCategory.BACKEND).orElseThrow();
        applicationRepository.saveAndFlush(Application.submit(project, role, applicant, "첫째", now));

        assertThatThrownBy(() ->
                applicationRepository.saveAndFlush(Application.submit(project, role, applicant, "둘째", now)))
                .isInstanceOf(DataIntegrityViolationException.class)
                // 진짜 DB(H2)가 던진 예외도 "중복 지원"으로 알아보는지 확인
                .satisfies(e -> assertThat(ApplicationService.isDuplicateApplication((DataIntegrityViolationException) e)).isTrue());
    }

    @Test
    @DisplayName("유니크가 아닌 무결성 오류(FK 위반 등)는 중복 지원으로 보지 않는다")
    void otherIntegrityErrorIsNotDuplicate() {
        // 서비스 흐름으로는 FK 위반을 만들기 어려워서 예외를 직접 만들어 넣는다
        var fkViolation = new DataIntegrityViolationException("FK 위반",
                new org.hibernate.exception.ConstraintViolationException("FK 위반", null, "fk_application_project"));
        var noConstraintName = new DataIntegrityViolationException("이름 없는 오류");

        assertThat(ApplicationService.isDuplicateApplication(fkViolation)).isFalse();
        assertThat(ApplicationService.isDuplicateApplication(noConstraintName)).isFalse();
    }
}
