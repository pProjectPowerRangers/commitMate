package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.Application;
import com.commitmate.backend.application.ApplyErrorCode;
import com.commitmate.backend.application.ApplyException;
import com.commitmate.backend.application.manage.dto.ApplicantDetailResponse;
import com.commitmate.backend.application.manage.dto.MyMatchResponse;
import com.commitmate.backend.application.manage.dto.MyMatchResponse.Viewer;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.MatchingConfig;
import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.SkillEffect;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.*;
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
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 내 매칭 미리보기 (C-9). 상황은 ApplicantManageServiceTest(C-4)와 같은 숫자를 쓴다:
 * 팀장(Java 3, Spring Boot 3), 요구 Java·Spring Boot·React 필수 r2 + Docker 우대 r2 → 팀 커버리지 60.
 * <ul>
 *   <li>A (Java 4, Spring Boot 4, Docker 1, 주 10시간, 주말) → 지원자 목록에서 매칭 59, 기여도 13</li>
 *   <li>B (React 3, Java 1, Docker 2, Kotlin 2, 주 6시간, 주말) → 매칭 47, 기여도 100</li>
 * </ul>
 * 미리보기 숫자가 지원 뒤 팀장이 보는 숫자와 같아야 한다 (같은 계산기, 같은 스냅샷).
 *
 * <p>사용자 가능 시간·시간대는 리플렉션 대신 프로필 수정과 같은 {@code User.updateProfile()}로 넣는다 (#105 현서 리뷰).
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, TimeConfig.class, MatchingConfig.class, MatchingService.class,
        ProjectService.class, SkillService.class, TeamService.class, ProjectSnapshotLoader.class, ApplicantQueryService.class,
        MyMatchService.class})
@DisplayName("내 매칭 미리보기 (C-9)")
class MyMatchServiceTest {

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired TeamService teamService;
    @Autowired MyMatchService myMatchService;
    @Autowired ApplicantQueryService applicantQueryService;
    @Autowired Clock clock;

    Skill java, spring, react, docker, kotlin;
    Long leader, userA, userB, noSkills;
    Long projectId;

    @BeforeEach
    void setUp() {
        java = skill("Java", SkillCategory.BACKEND);
        spring = skill("Spring Boot", SkillCategory.BACKEND);
        react = skill("React", SkillCategory.FRONTEND);
        docker = skill("Docker", SkillCategory.DEVOPS);
        kotlin = skill("Kotlin", SkillCategory.BACKEND);

        leader = user("leader@test.com", "팀장", 10, Set.of(), java, 3, spring, 3);
        userA = user("a@test.com", "지원자A", 10, Set.of(), java, 4, spring, 4, docker, 1);
        userB = user("b@test.com", "지원자B", 6, Set.of(), react, 3, java, 1, docker, 2, kotlin, 2);
        noSkills = user("n@test.com", "기술없음", 10, Set.of());
        projectId = saveProjectWithTeam().getId();
        flushAndClear();
    }

    @Test @DisplayName("지원 전 B: 매칭 47·기여도 100·커버리지 60 → 100, React는 FILLS")
    void candidateB() {
        MyMatchResponse res = myMatchService.myMatch(userB, projectId);

        assertThat(res.viewer()).isEqualTo(Viewer.CANDIDATE);
        assertThat(res.hasSkills()).isTrue();
        assertThat(res.matchScore()).isEqualTo(47);
        assertThat(res.contribution()).isEqualTo(100);
        assertThat(res.teamFullyCovered()).isFalse();
        assertThat(res.coverage()).isEqualTo(new ApplicantDetailResponse.Coverage(60, 100));
        assertThat(res.skills()).filteredOn(s -> s.name().equals("React"))
                .singleElement()
                .satisfies(s -> {
                    assertThat(s.applicantLevel()).isEqualTo(3);
                    assertThat(s.teamMaxLevel()).isZero();
                    assertThat(s.effect()).isEqualTo(SkillEffect.FILLS);
                });
        assertThat(res.reasons()).isNotEmpty();
    }

    @Test @DisplayName("미리보기 숫자 = 지원 뒤 팀장이 지원자 상세에서 보는 숫자 (A: 59·13)")
    void sameAsLeaderView() {
        MyMatchResponse preview = myMatchService.myMatch(userA, projectId);

        Long appId = submit(userA, SkillCategory.BACKEND);
        ApplicantDetailResponse leaderView = applicantQueryService.detail(leader, projectId, appId);

        assertThat(preview.matchScore()).isEqualTo(59).isEqualTo(leaderView.matchScore());
        assertThat(preview.contribution()).isEqualTo(13).isEqualTo(leaderView.contribution());
        assertThat(preview.scores()).isEqualTo(leaderView.scores());
        assertThat(preview.coverage()).isEqualTo(leaderView.coverage());
        assertThat(preview.skills()).isEqualTo(leaderView.skills());
        assertThat(preview.reasons()).isEqualTo(leaderView.reasons());
    }

    @Test @DisplayName("관심 분야가 프로젝트 분야(WEB)와 겹치면 관심 분야 점수 100이 반영된다")
    void interests() {
        Long webFan = user("w@test.com", "웹좋아", 6, Set.of(ProjectField.WEB), react, 3, java, 1, docker, 2, kotlin, 2);
        flushAndClear();

        MyMatchResponse res = myMatchService.myMatch(webFan, projectId);

        assertThat(res.scores().interest()).isEqualTo(100);
        assertThat(res.matchScore()).isEqualTo(67);     // B와 같은 기술 + 관심 분야 → 47 + 20
        assertThat(res.reasons()).contains("관심 분야가 프로젝트와 겹쳐요");
    }

    @Test @DisplayName("팀장이 보면 LEADER: 자기 자신을 뺀 팀과 비교, 기여도·커버리지·effect는 null")
    void leader() {
        MyMatchResponse res = myMatchService.myMatch(leader, projectId);

        assertThat(res.viewer()).isEqualTo(Viewer.LEADER);
        assertThat(res.contribution()).isNull();
        assertThat(res.coverage()).isNull();
        assertThat(res.skills()).allMatch(s -> s.effect() == null);
        assertThat(res.skills()).allMatch(s -> s.teamMaxLevel() == 0);  // 팀장만 있는 팀 - 나 = 빈 팀
    }

    @Test @DisplayName("승인되어 팀원이면 MEMBER: 기여도 null")
    void member() {
        Long appId = submit(userA, SkillCategory.BACKEND);
        Application app = em.find(Application.class, appId);
        app.approve();
        app.getRole().increaseFilled();
        teamService.addMember(projectId, userA, SkillCategory.BACKEND, LocalDateTime.now(clock));
        flushAndClear();

        MyMatchResponse res = myMatchService.myMatch(userA, projectId);

        assertThat(res.viewer()).isEqualTo(Viewer.MEMBER);
        assertThat(res.contribution()).isNull();
        assertThat(res.matchScore()).isEqualTo(59);     // 매칭 점수는 팀과 무관해서 그대로
    }

    @Test @DisplayName("기술이 하나도 없으면 hasSkills=false, 기여도 0")
    void noSkills() {
        MyMatchResponse res = myMatchService.myMatch(noSkills, projectId);

        assertThat(res.hasSkills()).isFalse();
        assertThat(res.scores().skill()).isZero();
        assertThat(res.contribution()).isZero();
        assertThat(res.coverage()).isEqualTo(new ApplicantDetailResponse.Coverage(60, 60));
    }

    @Test @DisplayName("팀이 요구 기술을 다 채웠으면 teamFullyCovered=true, 기여도 null")
    void fullyCovered() {
        Long b = submit(userB, SkillCategory.FRONTEND);   // B가 React를 채우면 팀 100
        Application app = em.find(Application.class, b);
        app.approve();
        app.getRole().increaseFilled();
        teamService.addMember(projectId, userB, SkillCategory.FRONTEND, LocalDateTime.now(clock));
        flushAndClear();

        MyMatchResponse res = myMatchService.myMatch(userA, projectId);

        assertThat(res.teamFullyCovered()).isTrue();
        assertThat(res.contribution()).isNull();
        assertThat(res.coverage()).isEqualTo(new ApplicantDetailResponse.Coverage(100, 100));
    }

    @Test @DisplayName("없는 프로젝트 → 404 PROJECT_001")
    void projectNotFound() {
        assertThatThrownBy(() -> myMatchService.myMatch(userA, 999_999L))
                .isInstanceOfSatisfying(ProjectException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_NOT_FOUND));
    }

    @Test @DisplayName("토큰의 회원이 DB에 없으면 → 404 APPLY_013")
    void userNotFound() {
        assertThatThrownBy(() -> myMatchService.myMatch(999_999L, projectId))
                .isInstanceOfSatisfying(ApplyException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ApplyErrorCode.APPLICANT_NOT_FOUND));
    }

    // ───────────── 준비 도우미 ─────────────

    Skill skill(String name, SkillCategory category) {
        Skill s = new Skill(name, category);
        em.persist(s);
        return s;
    }

    /** (기술, 레벨) 쌍을 받아 사용자를 저장한다. 시간·시간대·관심 분야는 프로필 수정 메서드로 */
    Long user(String email, String name, int weeklyHours, Set<ProjectField> interests, Object... skillLevels) {
        User u = new User(email, "encoded-password", name);
        u.updateProfile(null, null, null, null, null, weeklyHours, Set.of(TimeSlot.WEEKEND), interests);
        for (int i = 0; i < skillLevels.length; i += 2) {
            u.addSkill((Skill) skillLevels[i], (Integer) skillLevels[i + 1]);
        }
        em.persist(u);
        return u.getId();
    }

    Project saveProjectWithTeam() {
        LocalDate deadline = LocalDate.now(clock).plusDays(7);
        Project project = Project.builder()
                .leaderId(leader)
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
        project.addSkill(spring, true, 2);
        project.addSkill(react, true, 2);
        project.addSkill(docker, false, 2);
        project.assignLeaderRole(SkillCategory.BACKEND);
        projectRepository.save(project);
        teamRepository.save(Team.createWithLeader(project, leader, SkillCategory.BACKEND, LocalDateTime.now(clock)));
        return project;
    }

    Long submit(Long applicantId, SkillCategory role) {
        Project project = projectRepository.findById(projectId).orElseThrow();
        Application app = Application.submit(project, project.findRole(role).orElseThrow(), applicantId,
                "같이 하고 싶어요", LocalDateTime.now(clock));
        em.persist(app);
        flushAndClear();
        return app.getId();
    }

    void flushAndClear() {
        em.flush();
        em.clear();
    }
}
