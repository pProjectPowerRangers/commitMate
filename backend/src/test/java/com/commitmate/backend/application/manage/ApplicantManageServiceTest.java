package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.*;
import com.commitmate.backend.application.manage.dto.ApplicantDetailResponse;
import com.commitmate.backend.application.manage.dto.ApplicantListResponse;
import com.commitmate.backend.application.manage.dto.BalanceResponse;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.ApplicantBadge;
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
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;

/**
 * 지원자 목록·상세·팀 밸런스 (C-4). H2 + 진짜 저장소, 계산은 C-1 엔진 그대로.
 *
 * <p>상황 = 명세 예시표(applicants.md 4절, balance.md)와 같은 숫자:
 * 팀장(Java 3, Spring Boot 3), 요구 Java·Spring Boot·React 필수 r2 + Docker 우대 r2 → 팀 커버리지 60
 * <ul>
 *   <li>A (Java 4, Spring Boot 4, Docker 1, 주 10시간, 주말) BACKEND 지원, 먼저 → 매칭 59, 기여도 13</li>
 *   <li>B (React 3, Java 1, Docker 2, Kotlin 2, 주 6시간, 주말) FRONTEND 지원, 나중 → 매칭 47, 기여도 100</li>
 * </ul>
 * 기본 상황에선 A·B 둘 다 관심 분야를 안 적어서 관심 분야 점수 0. 관심 분야가 있을 때는 "관심 분야 점수" 묶음에서 본다.
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")   // 쿼리 수 세기용
@Import({JpaAuditingConfig.class, TimeConfig.class, MatchingConfig.class, MatchingService.class,
        ProjectService.class, SkillService.class, TeamService.class,
        ProjectSnapshotLoader.class, ApplicantQueryService.class, BalanceService.class,
        TeamBoardService.class, CombinationFinder.class})
@DisplayName("지원자 목록·상세·팀 밸런스 (C-4)")
class ApplicantManageServiceTest {

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired TeamService teamService;
    @Autowired ApplicantQueryService queryService;
    @Autowired BalanceService balanceService;
    @Autowired TeamBoardService teamBoardService;
    @Autowired CombinationFinder combinationFinder;
    @Autowired Clock clock;

    Skill java, spring, react, docker, kotlin;
    Long leader, userA, userB;
    Long projectId, appA, appB;
    LocalDateTime t0;

    @BeforeEach
    void setUp() {
        java = skill("Java", SkillCategory.BACKEND);
        spring = skill("Spring Boot", SkillCategory.BACKEND);
        react = skill("React", SkillCategory.FRONTEND);
        docker = skill("Docker", SkillCategory.DEVOPS);
        kotlin = skill("Kotlin", SkillCategory.BACKEND);

        leader = user("leader@test.com", "팀장현서", 10, java, 3, spring, 3);
        userA = user("a@test.com", "지원자A", 10, java, 4, spring, 4, docker, 1);
        userB = user("b@test.com", "지원자B", 6, react, 3, java, 1, docker, 2, kotlin, 2);

        Project project = saveProjectWithTeam();
        projectId = project.getId();
        t0 = LocalDateTime.now(clock).withNano(0);
        appA = submit(project, SkillCategory.BACKEND, userA, t0);                    // A가 먼저 지원
        appB = submit(project, SkillCategory.FRONTEND, userB, t0.plusHours(1));      // B가 나중
        flushAndClear();
    }

    // ───────────── 지원자 목록 ─────────────

    @Nested @DisplayName("지원자 목록")
    class ListApplicants {

        @Test @DisplayName("기본(기여도순): B(기여도 100)가 A(13)보다 위, 숫자는 명세 예시표와 같다")
        void contributionOrder() {
            ApplicantListResponse res = queryService.list(leader, projectId, null, null);

            assertThat(res.sort()).isEqualTo("contribution");
            assertThat(res.status()).isEqualTo(ApplicationStatus.PENDING);
            assertThat(res.teamCoverage().score()).isEqualTo(60);
            assertThat(res.teamCoverage().fullyCovered()).isFalse();
            assertThat(res.applicants()).extracting(ApplicantListResponse.Card::applicationId).containsExactly(appB, appA);

            ApplicantListResponse.Card b = res.applicants().get(0);
            assertThat(b.matchScore()).isEqualTo(47);
            assertThat(b.contribution()).isEqualTo(100);
            assertThat(b.applicant().nickname()).isEqualTo("지원자B");
            assertThat(b.role().code()).isEqualTo("FRONTEND");
            assertThat(b.role().name()).isEqualTo("프론트엔드");
            assertThat(b.summary().requiredHave()).containsExactly(new ApplicantListResponse.Have("React", true));
            assertThat(b.summary().requiredMissing()).containsExactly("Java", "Spring Boot");
            assertThat(b.summary().slotMatch()).isTrue();
            assertThat(b.badges()).containsExactly(ApplicantBadge.COVERED_BY_TEAM);
            assertThat(b.appliedAt().getOffset().getTotalSeconds()).isEqualTo(9 * 3600);    // +09:00

            ApplicantListResponse.Card a = res.applicants().get(1);
            assertThat(a.matchScore()).isEqualTo(59);       // 0.6×65 + 0.2×0 + 0.2×100
            assertThat(a.contribution()).isEqualTo(13);     // 60 → 65, 빈칸 40 중 5 = 12.5 → 13
            assertThat(a.summary().requiredHave()).extracting(ApplicantListResponse.Have::name)
                    .containsExactly("Java", "Spring Boot");
            assertThat(a.summary().requiredMissing()).containsExactly("React");
            assertThat(a.badges()).isEmpty();               // React가 없는데 팀도 없음 → "팀이 충족 중" 아님
        }

        @Test @DisplayName("sort=match: 매칭 점수가 높은 A가 위")
        void matchOrder() {
            ApplicantListResponse res = queryService.list(leader, projectId, "match", null);

            assertThat(res.sort()).isEqualTo("match");
            assertThat(res.applicants()).extracting(ApplicantListResponse.Card::applicationId).containsExactly(appA, appB);
        }

        @Test @DisplayName("sort=date: 먼저 지원한 A가 위 (대소문자 안 가림)")
        void dateOrder() {
            ApplicantListResponse res = queryService.list(leader, projectId, "DATE", null);

            assertThat(res.applicants()).extracting(ApplicantListResponse.Card::applicationId).containsExactly(appA, appB);
        }

        @Test @DisplayName("승인된 사람(status=APPROVED): 기여도 null, fills false, 정원 초과 배지 없음")
        void approvedHasNoContribution() {
            approve(appA, userA, SkillCategory.BACKEND);

            ApplicantListResponse res = queryService.list(leader, projectId, "contribution", "APPROVED");

            assertThat(res.applicants()).hasSize(1);
            ApplicantListResponse.Card a = res.applicants().get(0);
            assertThat(a.status()).isEqualTo(ApplicationStatus.APPROVED);
            assertThat(a.contribution()).isNull();
            assertThat(a.summary().requiredHave()).allMatch(h -> !h.fills());
            assertThat(a.badges()).doesNotContain(ApplicantBadge.ROLE_FULL);   // BACKEND 2/2가 됐지만 본인은 이미 팀원
            assertThat(res.teamCoverage().score()).isEqualTo(65);               // A가 팀에 들어가서 Docker 1/2
        }

        @Test @DisplayName("지원한 역할이 이미 다 찼으면 ROLE_FULL 배지 (점수는 계산)")
        void roleFullBadge() {
            Long userC = user("c@test.com", "지원자C", 10, java, 2);
            Project project = projectRepository.findById(projectId).orElseThrow();
            Long appC = submit(project, SkillCategory.BACKEND, userC, t0.plusHours(2));
            flushAndClear();
            approve(appA, userA, SkillCategory.BACKEND);     // BACKEND 2/2

            ApplicantListResponse res = queryService.list(leader, projectId, null, null);

            ApplicantListResponse.Card c = res.applicants().stream()
                    .filter(card -> card.applicationId().equals(appC)).findFirst().orElseThrow();
            assertThat(c.badges()).contains(ApplicantBadge.ROLE_FULL);
        }

        @Test @DisplayName("지원자가 없으면 빈 배열")
        void empty() {
            ApplicantListResponse res = queryService.list(leader, projectId, null, "REJECTED");

            assertThat(res.applicants()).isEmpty();
        }

        @Test @DisplayName("쿼리 수는 지원자 수와 상관없이 같다 (N+1 없음)")
        void constantQueryCount() {
            long withTwo = countQueries(() -> queryService.list(leader, projectId, null, null));

            Project project = projectRepository.findById(projectId).orElseThrow();
            for (int i = 0; i < 3; i++) {
                Long u = user("n" + i + "@test.com", "추가" + i, 10, java, 2, react, 1);
                submit(project, SkillCategory.FRONTEND, u, t0.plusHours(3 + i));
            }
            flushAndClear();
            long withFive = countQueries(() -> queryService.list(leader, projectId, null, null));

            System.out.println("[C-4] 지원자 2명 쿼리 " + withTwo + "개, 5명 쿼리 " + withFive + "개");
            assertThat(withFive).isEqualTo(withTwo);
        }
    }

    // ───────────── 관심 분야 점수 ─────────────
    // 관심 분야를 연결하면 ① 점수 ② 추천 이유 ③ 목록 정렬이 바뀌고, ④ 쿼리 수는 안 늘어나는지 확인하는 묶음
    @Nested @DisplayName("관심 분야 점수 (프로필의 관심 분야 연결)")
    class Interests {

        @Test @DisplayName("B가 프로젝트 분야(WEB)를 관심 분야로 적으면: 관심 분야 100, 매칭 47 → 67, 추천 이유에 \"겹쳐요\"")
        void overlapping() {
            interests(userB, ProjectField.WEB, ProjectField.AI);     // 프로젝트 분야는 WEB 하나 → 1 ÷ 1 × 100

            ApplicantDetailResponse res = queryService.detail(leader, projectId, appB);

            assertThat(res.scores()).isEqualTo(new ApplicantDetailResponse.Scores(55, 100, 72));
            assertThat(res.matchScore()).isEqualTo(67);     // 0.6×55 + 0.2×100 + 0.2×72 = 67.4 → 67
            assertThat(res.reasons()).contains("관심 분야가 프로젝트와 겹쳐요");
        }

        @Test @DisplayName("관심 분야가 프로젝트 분야와 하나도 안 겹치면 0점, \"겹쳐요\" 이유 없음")
        void notOverlapping() {
            interests(userB, ProjectField.AI, ProjectField.GAME);

            ApplicantDetailResponse res = queryService.detail(leader, projectId, appB);

            assertThat(res.scores().interest()).isZero();
            assertThat(res.matchScore()).isEqualTo(47);     // 관심 분야를 안 적었을 때와 같다
            assertThat(res.reasons()).doesNotContain("관심 분야가 프로젝트와 겹쳐요");
        }

        @Test @DisplayName("목록에도 반영: B만 WEB을 적으면 매칭순이 A(59) > B(47) 에서 B(67) > A(59)로 바뀐다")
        void listUsesInterests() {
            interests(userB, ProjectField.WEB);

            ApplicantListResponse res = queryService.list(leader, projectId, "match", null);

            assertThat(res.applicants()).extracting(ApplicantListResponse.Card::applicationId).containsExactly(appB, appA);
            assertThat(res.applicants()).extracting(ApplicantListResponse.Card::matchScore).containsExactly(67, 59);
        }

        @Test @DisplayName("관심 분야를 읽어도 쿼리 수는 지원자 수와 상관없이 같다 (batch fetch, N+1 없음)")
        void constantQueryCountWithInterests() {
            interests(userA, ProjectField.WEB);
            interests(userB, ProjectField.WEB, ProjectField.AI);
            long withTwo = countQueries(() -> queryService.list(leader, projectId, null, null));

            Project project = projectRepository.findById(projectId).orElseThrow();
            List<Long> added = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                Long u = user("i" + i + "@test.com", "관심" + i, 10, java, 2, react, 1);
                submit(project, SkillCategory.FRONTEND, u, t0.plusHours(3 + i));
                added.add(u);
            }
            flushAndClear();
            added.forEach(u -> interests(u, ProjectField.WEB, ProjectField.DATA));  // interests()가 영속성 컨텍스트를 비우니 지원서를 다 넣은 뒤에
            long withFive = countQueries(() -> queryService.list(leader, projectId, null, null));

            System.out.println("[관심 분야] 지원자 2명 쿼리 " + withTwo + "개, 5명 쿼리 " + withFive + "개");
            assertThat(withFive).isEqualTo(withTwo);
        }
    }

    // ───────────── 지원자 상세 ─────────────

    @Nested @DisplayName("지원자 상세")
    class Detail {

        @Test @DisplayName("B: 점수 내역 55/0/72, 커버리지 60→100, 기술별 3색, 추가 보유 기술 Kotlin")
        void detailOfB() {
            ApplicantDetailResponse res = queryService.detail(leader, projectId, appB);

            assertThat(res.matchScore()).isEqualTo(47);
            assertThat(res.scores()).isEqualTo(new ApplicantDetailResponse.Scores(55, 0, 72));
            assertThat(res.contribution()).isEqualTo(100);
            assertThat(res.coverage()).isEqualTo(new ApplicantDetailResponse.Coverage(60, 100));
            assertThat(res.role().remaining()).isEqualTo(1);
            assertThat(res.motivation()).isEqualTo("같이 하고 싶어요");
            assertThat(res.applicant().temperature()).isEqualTo(36.5);   // 협업 온도(B-8): 평가 전 기본값
            assertThat(res.applicant().reviewCount()).isZero();          // 받은 평가 수: 아직 0건 → 36.5℃가 기본값임을 알 수 있다
            assertThat(res.skills()).extracting(ApplicantDetailResponse.SkillRow::name, ApplicantDetailResponse.SkillRow::effect)
                    .containsExactly(
                            tuple("React", SkillEffect.FILLS),
                            tuple("Java", SkillEffect.ALREADY_COVERED),
                            tuple("Spring Boot", SkillEffect.ALREADY_COVERED),
                            tuple("Docker", SkillEffect.FILLS));
            assertThat(res.extraSkills()).containsExactly(new ApplicantDetailResponse.ExtraSkill(kotlin.getId(), "Kotlin", 2));
            assertThat(res.reasons()).isNotEmpty();
            assertThat(res.badges()).containsExactly(ApplicantBadge.COVERED_BY_TEAM);
        }

        @Test @DisplayName("승인된 지원서: coverage·contribution·effect 모두 null")
        void approvedDetail() {
            approve(appA, userA, SkillCategory.BACKEND);

            ApplicantDetailResponse res = queryService.detail(leader, projectId, appA);

            assertThat(res.coverage()).isNull();
            assertThat(res.contribution()).isNull();
            assertThat(res.skills()).allMatch(s -> s.effect() == null);
        }

        @Test @DisplayName("다른 프로젝트의 지원서 번호 → 404 APPLY_001")
        void otherProjectsApplication() {
            Project other = saveProjectWithTeam();
            Long otherApp = submit(other, SkillCategory.FRONTEND, userB, t0);
            flushAndClear();

            assertThatThrownBy(() -> queryService.detail(leader, projectId, otherApp))
                    .isInstanceOfSatisfying(ApplyException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ApplyErrorCode.APPLICATION_NOT_FOUND));
        }

        @Test @DisplayName("취소된 지원서 → 404 APPLY_001")
        void canceled() {
            em.find(Application.class, appA).cancel();
            flushAndClear();

            assertThatThrownBy(() -> queryService.detail(leader, projectId, appA))
                    .isInstanceOfSatisfying(ApplyException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ApplyErrorCode.APPLICATION_NOT_FOUND));
        }
    }

    // ───────────── 팀 밸런스 ─────────────

    @Nested @DisplayName("팀 밸런스")
    class Balance {

        @Test @DisplayName("커버리지 60, 기술은 필수 먼저·부족한 것 먼저, 제안 최대 3개, 검토 중 2명")
        void balance() {
            BalanceResponse res = balanceService.balance(leader, projectId);

            assertThat(res.coverage()).isEqualTo(new BalanceResponse.Coverage(60, false));
            assertThat(res.skills()).extracting(BalanceResponse.SkillRow::name, BalanceResponse.SkillRow::status,
                            BalanceResponse.SkillRow::fulfillment, BalanceResponse.SkillRow::weight)
                    .containsExactly(
                            tuple("React", "MISSING", 0, 3),
                            tuple("Java", "FULFILLED", 100, 3),
                            tuple("Spring Boot", "FULFILLED", 100, 3),
                            tuple("Docker", "MISSING", 0, 1));
            assertThat(res.skills().get(1).coveredBy())
                    .containsExactly(new BalanceResponse.CoveredBy(leader, "팀장현서", 3));
            assertThat(res.roles()).extracting(BalanceResponse.RoleRow::code, BalanceResponse.RoleRow::filled,
                            BalanceResponse.RoleRow::remaining, BalanceResponse.RoleRow::status)
                    .containsExactly(tuple("BACKEND", 1, 1, "OPEN"), tuple("FRONTEND", 0, 1, "OPEN"));
            assertThat(res.suggestions()).extracting(BalanceResponse.Suggestion::type)
                    .containsExactly("SKILL_MISSING", "ROLE_OPEN", "ROLE_OPEN");   // 필수 React → 남은 역할 2개 (최대 3개라 Docker는 잘림)
            assertThat(res.suggestions().get(0).targetId()).isEqualTo(react.getId());
            assertThat(res.pendingApplicantCount()).isEqualTo(2);
            assertThat(res.calculatedAt().getOffset().getTotalSeconds()).isEqualTo(9 * 3600);
        }

        @Test @DisplayName("검토 중 지원자는 계산에 안 들어가고, 승인되면 들어간다")
        void approvedMemberCounts() {
            approve(appB, userB, SkillCategory.FRONTEND);

            BalanceResponse res = balanceService.balance(leader, projectId);

            assertThat(res.coverage()).isEqualTo(new BalanceResponse.Coverage(100, true));
            assertThat(res.pendingApplicantCount()).isEqualTo(1);
            BalanceResponse.SkillRow javaRow = res.skills().stream().filter(s -> s.name().equals("Java")).findFirst().orElseThrow();
            assertThat(javaRow.coveredBy()).extracting(BalanceResponse.CoveredBy::level).containsExactly(3, 1);    // 레벨 높은 순
        }

        @Test @DisplayName("레벨이 모자라면 PARTIAL, fulfillment는 반올림 (요구 3에 팀 2 → 67)")
        void partial() {
            BalanceResponse.SkillRow row = new BalanceResponse.SkillRow(1L, "Java", "REQUIRED", 3, 3, 2, 67, "PARTIAL", List.of());
            var suggestions = BalanceService.suggestions(List.of(row), List.of());

            assertThat(suggestions).extracting(BalanceResponse.Suggestion::type).containsExactly("SKILL_PARTIAL");
            assertThat(suggestions.get(0).message()).contains("팀 2 / 요구 3");
        }

        @Test @DisplayName("부족한 게 하나도 없으면 ALL_COVERED 하나")
        void allCovered() {
            BalanceResponse.SkillRow row = new BalanceResponse.SkillRow(1L, "Java", "REQUIRED", 3, 2, 3, 100, "FULFILLED", List.of());
            BalanceResponse.RoleRow role = new BalanceResponse.RoleRow(1L, "BACKEND", "백엔드", 1, 1, 0, "FULL");

            var suggestions = BalanceService.suggestions(List.of(row), List.of(role));

            assertThat(suggestions).extracting(BalanceResponse.Suggestion::type, BalanceResponse.Suggestion::targetId)
                    .containsExactly(tuple("ALL_COVERED", null));
        }
    }

    // ───────────── 팀장 AI 도우미가 쓰는 자료 ─────────────

    @Nested @DisplayName("팀장 AI 도우미가 쓰는 자료 (TeamBoard)")
    class Board {

        @Test @DisplayName("지원자 탭·상세와 순서·숫자가 같다")
        void sameAsApplicantTab() {
            TeamBoard board = teamBoardService.load(leader, projectId);
            ApplicantListResponse list = queryService.list(leader, projectId, null, null);

            assertThat(board.balance().coverage().score()).isEqualTo(60);
            assertThat(board.memberNames()).containsExactly("팀장현서");
            assertThat(board.candidates()).hasSize(2);
            for (int i = 0; i < 2; i++) {
                TeamBoard.Candidate c = board.candidates().get(i);
                ApplicantListResponse.Card card = list.applicants().get(i);
                assertThat(c.applicationId()).isEqualTo(card.applicationId());
                assertThat(c.matchScore()).isEqualTo(card.matchScore());
                assertThat(c.contribution()).isEqualTo(card.contribution());
                assertThat(c.requiredMissing()).isEqualTo(card.summary().requiredMissing());
                assertThat(c.coverageAfter()).isEqualTo(queryService.detail(leader, projectId, c.applicationId()).coverage().after());
            }
            assertThat(board.candidates().getFirst().fills()).containsExactly("React", "Docker");
            assertThat(board.candidates().getFirst().timeSlots()).containsExactly(TimeSlot.WEEKEND);
        }

        @Test @DisplayName("A+B 조합을 비교할 수 있고, 승인된 사람은 지원자에서 빠진다")
        void combinationAndApproved() {
            TeamBoard board = teamBoardService.load(leader, projectId);
            CombinationFinder.Result result = combinationFinder.best(board, board.candidates(), List.of(), 2, 3);
            assertThat(result.total()).isEqualTo(1);
            assertThat(result.best().getFirst().coverageAfter()).isEqualTo(100);

            approve(appA, userA, SkillCategory.BACKEND);
            assertThat(teamBoardService.load(leader, projectId).candidates())
                    .extracting(TeamBoard.Candidate::applicationId).containsExactly(appB);
        }

        @Test @DisplayName("팀장이 아니면 403")
        void notLeader() {
            assertThatThrownBy(() -> teamBoardService.load(userA, projectId)).isInstanceOfSatisfying(ApplyException.class,
                    e -> assertThat(e.getErrorCode()).isEqualTo(ApplyErrorCode.NOT_LEADER));
        }
    }

    // ───────────── 권한·입력 ─────────────

    @Nested @DisplayName("권한·입력 검사")
    class Guards {

        @Test @DisplayName("팀장이 아니면 목록·상세·밸런스 모두 403 APPLY_014")
        void notLeader() {
            assertNotLeader(() -> queryService.list(userA, projectId, null, null));
            assertNotLeader(() -> queryService.detail(userA, projectId, appA));
            assertNotLeader(() -> balanceService.balance(userA, projectId));
        }

        @Test @DisplayName("없는 프로젝트 → 404 PROJECT_001")
        void projectNotFound() {
            assertThatThrownBy(() -> balanceService.balance(leader, 9999L))
                    .isInstanceOfSatisfying(ProjectException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_NOT_FOUND));
        }

        @Test @DisplayName("sort가 목록에 없음 → 400 APPLY_015, status가 목록에 없음(CANCELED 포함) → 400 APPLY_016")
        void invalidParams() {
            assertThatThrownBy(() -> queryService.list(leader, projectId, "score", null))
                    .isInstanceOfSatisfying(ApplyException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ApplyErrorCode.INVALID_SORT));
            assertThatThrownBy(() -> queryService.list(leader, projectId, null, "CANCELED"))
                    .isInstanceOfSatisfying(ApplyException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ApplyErrorCode.INVALID_STATUS));
        }

        void assertNotLeader(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
            assertThatThrownBy(call).isInstanceOfSatisfying(ApplyException.class,
                    e -> assertThat(e.getErrorCode()).isEqualTo(ApplyErrorCode.NOT_LEADER));
        }
    }

    // ───────────── 준비 도우미 ─────────────

    Skill skill(String name, SkillCategory category) {
        Skill s = new Skill(name, category);
        em.persist(s);
        return s;
    }

    /** (기술, 레벨) 쌍을 받아 사용자를 저장한다. User에 시간 setter가 아직 없어서(A-3) 테스트에서만 필드를 직접 넣음 */
    Long user(String email, String name, int weeklyHours, Object... skillLevels) {
        User u = new User(email, "encoded-password", name);
        ReflectionTestUtils.setField(u, "weeklyHours", weeklyHours);
        ReflectionTestUtils.setField(u, "timeSlots", new HashSet<>(Set.of(TimeSlot.WEEKEND)));
        for (int i = 0; i < skillLevels.length; i += 2) {
            u.addSkill((Skill) skillLevels[i], (Integer) skillLevels[i + 1]);
        }
        em.persist(u);
        return u.getId();
    }

    /** 관심 분야만 바꾼다. updateProfile은 학과·시간 등 전부를 덮어써서, 테스트에선 필드만 직접 넣음 (weeklyHours와 같은 방식) */
    void interests(Long userId, ProjectField... fields) {
        User u = em.find(User.class, userId);
        ReflectionTestUtils.setField(u, "interests", new HashSet<>(Set.of(fields)));
        flushAndClear();
    }

    /** ProjectService.create처럼 프로젝트와 팀(팀장 포함)을 같이 저장 */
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

    /** 지원 시각을 정해서 넣으려고 서비스 대신 엔티티로 직접 만든다 */
    Long submit(Project project, SkillCategory role, Long applicantId, LocalDateTime at) {
        Application app = Application.submit(project, project.findRole(role).orElseThrow(), applicantId, "같이 하고 싶어요", at);
        em.persist(app);
        return app.getId();
    }

    /** C-3 승인과 같은 효과: APPROVED + 역할 충원 + 팀원 추가 */
    void approve(Long applicationId, Long userId, SkillCategory role) {
        Application app = em.find(Application.class, applicationId);
        app.approve();
        app.getRole().increaseFilled();
        teamService.addMember(projectId, userId, role, LocalDateTime.now(clock));
        flushAndClear();
    }

    void flushAndClear() {
        em.flush();
        em.clear();
    }

    long countQueries(Runnable call) {
        Statistics stats = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        em.clear();
        stats.clear();
        call.run();
        return stats.getPrepareStatementCount();
    }
}
