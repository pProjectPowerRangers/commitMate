package com.commitmate.backend.project.review;

import com.commitmate.backend.application.ProjectApplicationsAdapter;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.global.exception.BusinessException;
import com.commitmate.backend.global.exception.ErrorCode;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectErrorCode;
import com.commitmate.backend.project.ProjectManageService;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.project.review.dto.KeywordCount;
import com.commitmate.backend.project.review.dto.ReviewCreateRequest;
import com.commitmate.backend.project.review.dto.ReviewRequestResponse;
import com.commitmate.backend.project.review.dto.ReviewTargetsResponse;
import com.commitmate.backend.project.review.dto.ReviewTargetsResponse.Status;
import com.commitmate.backend.project.review.dto.TemperatureResponse;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.Team;
import com.commitmate.backend.team.TeamRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import com.commitmate.backend.user.UserService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.Set;

import static com.commitmate.backend.project.review.PraiseKeyword.*;
import static com.commitmate.backend.project.review.RegretKeyword.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 팀원 평가·협업 온도 (B-8). H2 + 진짜 저장소.
 *
 * <p>"지금"은 2026-12-10 12:00(서울)로 고정. 기본 팀: 팀장 리더 + 팀원 A·B, 모두 30일 전 합류, 3일 전 완료.
 * 팀원 LATE는 완료 5일 전에 합류 → 함께한 기간 7일 미만.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, ReviewService.class, CollabTemperatureService.class,
        TeamService.class, UserService.class, SkillService.class,
        ProjectService.class, ProjectManageService.class, ProjectApplicationsAdapter.class,
        ReviewServiceTest.FixedClock.class})
@DisplayName("팀원 평가·협업 온도 (B-8)")
class ReviewServiceTest {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 12, 0);

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(ZonedDateTime.of(NOW, TimeConfig.SEOUL).toInstant(), TimeConfig.SEOUL);
        }
    }

    @Autowired EntityManager em;
    @Autowired ProjectRepository projectRepository;
    @Autowired TeamRepository teamRepository;
    @Autowired UserRepository userRepository;
    @Autowired ReviewService reviewService;
    @Autowired CollabTemperatureService temperatureService;
    @Autowired ProjectManageService projectManageService;

    Long leader;
    Long a;
    Long b;
    Long late;
    Long outsider;
    Long projectId;
    int skillSeq;   // 요구 기술 이름이 유니크라 프로젝트마다 다른 이름을 쓴다

    @BeforeEach
    void setUp() {
        leader = user("leader");
        a = user("a");
        b = user("b");
        late = user("late");
        outsider = user("outsider");
        projectId = projectWithTeam(NOW.minusDays(30), NOW.minusDays(3));
    }

    // ───────────── 준비 도우미 ─────────────

    Long user(String id) {
        return userRepository.save(new User(id + "@test.dev", "pw", id)).getId();
    }

    /** 팀장·A·B는 joinedAt에, LATE는 완료 5일 전에 합류. completedAt이 null이면 진행 중으로 둔다 */
    Long projectWithTeam(LocalDateTime joinedAt, LocalDateTime completedAt) {
        Project project = Project.builder()
                .leaderId(leader)
                .title("CommitMate")
                .description("팀 빌딩 서비스")
                .fields(Set.of(ProjectField.WEB))
                .deadline(LocalDate.of(2026, 10, 1))
                .startDate(LocalDate.of(2026, 10, 2))
                .endDate(LocalDate.of(2026, 12, 31))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(SkillCategory.BACKEND, 3);
        project.addRole(SkillCategory.FRONTEND, 2);
        Skill required = new Skill("Req-B8-" + (++skillSeq), SkillCategory.BACKEND);
        em.persist(required);   // project_skill이 FK로 가리키므로 먼저 저장 (#107)
        project.addSkill(required, true, 2);
        project.assignLeaderRole(SkillCategory.BACKEND);
        projectRepository.save(project);

        Team team = Team.createWithLeader(project, leader, SkillCategory.BACKEND, joinedAt);
        team.addMember(a, SkillCategory.BACKEND, joinedAt);
        team.addMember(b, SkillCategory.FRONTEND, joinedAt);
        LocalDateTime lateJoin = (completedAt == null ? NOW : completedAt).minusDays(5);
        team.addMember(late, SkillCategory.FRONTEND, lateJoin);
        teamRepository.save(team);

        project.close();
        project.start();
        if (completedAt != null) {
            project.complete(completedAt);
        }
        em.flush();
        return project.getId();
    }

    ReviewCreateRequest praise(Long reviewee, PraiseKeyword... praises) {
        return new ReviewCreateRequest(reviewee, Set.of(praises), Set.of());
    }

    BigDecimal temperatureOf(Long userId) {
        em.flush();
        em.clear();   // 온도는 DB UPDATE로 바뀌어서, 영속성 컨텍스트에 남은 옛 값 대신 DB에서 다시 읽는다
        return userRepository.findById(userId).orElseThrow().getTemperature();
    }

    static void assertError(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }

    // ───────────── 테스트 ─────────────

    @Nested
    @DisplayName("온도 계산")
    class Temperature {

        @Test
        @DisplayName("새 회원은 36.5℃, 평가 0건에서 시작한다")
        void start() {
            User user = userRepository.findById(outsider).orElseThrow();
            assertThat(user.getTemperature()).isEqualByComparingTo("36.5");
            assertThat(user.getReviewCount()).isZero();
        }

        @Test
        @DisplayName("상태 변경 API로 완료하면 팀원 전원(팀장 포함) +0.2, 팀 밖 사람은 그대로")
        void completionBonus() {
            Long inProgress = projectWithTeam(NOW.minusDays(20), null);

            projectManageService.changeStatus(leader, inProgress, ProjectStatus.COMPLETED);

            assertThat(temperatureOf(leader)).isEqualByComparingTo("36.7");
            assertThat(temperatureOf(a)).isEqualByComparingTo("36.7");
            assertThat(temperatureOf(late)).isEqualByComparingTo("36.7");
            assertThat(temperatureOf(outsider)).isEqualByComparingTo("36.5");
            assertThat(userRepository.findById(a).orElseThrow().getReviewCount()).isZero();  // 완료 보너스는 평가 수에 안 셈
        }

        @Test
        @DisplayName("상세 설계 예시: 완료(+0.2) 후 칭찬 2·3·1개를 받으면 36.5 → 37.3℃, 평가 3건")
        void designExample() {
            Long inProgress = projectWithTeam(NOW.minusDays(20), null);
            projectManageService.changeStatus(leader, inProgress, ProjectStatus.COMPLETED);
            // late는 이 프로젝트에서 5일만 함께해서 평가할 수 없으므로, 세 번째 평가는 다른 완료 프로젝트에서 받는다
            reviewService.write(a, inProgress, praise(leader, FINISHES_TASKS, ON_TIME));
            reviewService.write(b, inProgress, praise(leader, FINISHES_TASKS, ON_TIME, QUICK_REPLY));
            reviewService.write(a, projectId, praise(leader, CLEAN_CODE));

            assertThat(temperatureOf(leader)).isEqualByComparingTo("37.3");
            assertThat(userRepository.findById(leader).orElseThrow().getReviewCount()).isEqualTo(3);
        }

        @Test
        @DisplayName("아쉬움은 온도를 내리고, 칭찬과 같이 고르면 합친 값만큼 바뀐다")
        void regrets() {
            reviewService.write(a, projectId, new ReviewCreateRequest(b, Set.of(CLEAN_CODE), Set.of(SLOW_REPLY, LATE)));

            assertThat(temperatureOf(b)).isEqualByComparingTo("36.2");   // 36.5 + 0.1 − 0.4
        }

        @Test
        @DisplayName("온도는 0℃ 아래로, 99℃ 위로 가지 않는다")
        void clamp() {
            userRepository.addTemperature(a, new BigDecimal("-36.3"), 0, BigDecimal.ZERO, new BigDecimal("99"));  // 0.2℃
            userRepository.addTemperature(b, new BigDecimal("62.4"), 0, BigDecimal.ZERO, new BigDecimal("99"));   // 98.9℃

            reviewService.write(leader, projectId, new ReviewCreateRequest(a, Set.of(), Set.of(SLOW_REPLY, LATE)));
            reviewService.write(leader, projectId, praise(b, FINISHES_TASKS, ON_TIME, QUICK_REPLY));

            assertThat(temperatureOf(a)).isEqualByComparingTo("0");
            assertThat(temperatureOf(b)).isEqualByComparingTo("99");
        }
    }

    @Nested
    @DisplayName("평가 규칙")
    class Rules {

        @Test
        @DisplayName("평가는 저장되고 키워드와 바뀐 온도(delta)가 남는다")
        void saved() {
            var response = reviewService.write(a, projectId, praise(b, CLEAN_CODE, FINISHES_TASKS));

            PeerReview review = em.find(PeerReview.class, response.reviewId());
            assertThat(review.getPraises()).containsExactlyInAnyOrder(CLEAN_CODE, FINISHES_TASKS);
            assertThat(review.getDelta()).isEqualByComparingTo("0.2");
            assertThat(response.praises()).extracting("code").containsExactly("FINISHES_TASKS", "CLEAN_CODE");  // enum 순서
        }

        @Test
        @DisplayName("없는 프로젝트 404 PROJECT_001")
        void projectNotFound() {
            assertError(() -> reviewService.write(a, 999_999L, praise(b, CLEAN_CODE)), ProjectErrorCode.PROJECT_NOT_FOUND);
        }

        @Test
        @DisplayName("팀원이 아닌 사람은 평가할 수 없다 403 REVIEW_003")
        void reviewerNotMember() {
            assertError(() -> reviewService.write(outsider, projectId, praise(b, CLEAN_CODE)), ReviewErrorCode.NOT_TEAM_MEMBER);
        }

        @Test
        @DisplayName("팀원이 아닌 사람을 평가할 수 없다 400 REVIEW_007")
        void revieweeNotMember() {
            assertError(() -> reviewService.write(a, projectId, praise(outsider, CLEAN_CODE)), ReviewErrorCode.REVIEWEE_NOT_MEMBER);
        }

        @Test
        @DisplayName("자기 자신은 평가할 수 없다 400 REVIEW_004")
        void self() {
            assertError(() -> reviewService.write(a, projectId, praise(a, CLEAN_CODE)), ReviewErrorCode.SELF_REVIEW);
        }

        @Test
        @DisplayName("완료 전에는 평가할 수 없다 409 REVIEW_001")
        void notCompleted() {
            Long inProgress = projectWithTeam(NOW.minusDays(20), null);

            assertError(() -> reviewService.write(a, inProgress, praise(b, CLEAN_CODE)), ReviewErrorCode.REVIEW_CLOSED);
        }

        @Test
        @DisplayName("완료 후 14일이 지나면 평가할 수 없다 409 REVIEW_001 (14일째까지는 가능)")
        void windowClosed() {
            Long day14 = projectWithTeam(NOW.minusDays(40), NOW.minusDays(14));
            Long day15 = projectWithTeam(NOW.minusDays(40), NOW.minusDays(14).minusMinutes(1));

            reviewService.write(a, day14, praise(b, CLEAN_CODE));
            assertError(() -> reviewService.write(a, day15, praise(b, CLEAN_CODE)), ReviewErrorCode.REVIEW_CLOSED);
        }

        @Test
        @DisplayName("함께한 기간이 7일 미만이면 서로 평가할 수 없다 409 REVIEW_008")
        void tooShort() {
            assertError(() -> reviewService.write(a, projectId, praise(late, CLEAN_CODE)), ReviewErrorCode.NOT_ENOUGH_TIME_TOGETHER);
            assertError(() -> reviewService.write(late, projectId, praise(a, CLEAN_CODE)), ReviewErrorCode.NOT_ENOUGH_TIME_TOGETHER);
        }

        @Test
        @DisplayName("같은 프로젝트에서 같은 사람을 두 번 평가할 수 없고, 온도도 한 번만 바뀐다 409 REVIEW_002")
        void twice() {
            reviewService.write(a, projectId, praise(b, CLEAN_CODE));

            assertError(() -> reviewService.write(a, projectId, praise(b, GOOD_DOCS)), ReviewErrorCode.ALREADY_REVIEWED);
            assertThat(temperatureOf(b)).isEqualByComparingTo("36.6");
        }

        @Test
        @DisplayName("다른 사람의 평가나, 같은 사람을 다른 프로젝트에서 평가하는 것은 따로 센다")
        void differentPairs() {
            Long other = projectWithTeam(NOW.minusDays(40), NOW.minusDays(1));

            reviewService.write(a, projectId, praise(b, CLEAN_CODE));
            reviewService.write(leader, projectId, praise(b, CLEAN_CODE));
            reviewService.write(a, other, praise(b, CLEAN_CODE));

            assertThat(temperatureOf(b)).isEqualByComparingTo("36.8");
        }
    }

    @Nested
    @DisplayName("화면용 조회")
    class Queries {

        @Test
        @DisplayName("평가하기 화면: 나를 뺀 팀원과 각자 상태 (평가함·7일 미만·평가 가능)")
        void targets() {
            reviewService.write(a, projectId, praise(b, CLEAN_CODE));

            ReviewTargetsResponse response = reviewService.targets(a, projectId);

            assertThat(response.open()).isTrue();
            assertThat(response.reviewDeadline().toLocalDateTime()).isEqualTo(NOW.minusDays(3).plusDays(14));
            assertThat(response.targets())
                    .extracting(ReviewTargetsResponse.Target::userId, ReviewTargetsResponse.Target::status)
                    .containsExactlyInAnyOrder(
                            tuple(leader, Status.REVIEWABLE),
                            tuple(b, Status.REVIEWED),
                            tuple(late, Status.TOO_SHORT));
        }

        @Test
        @DisplayName("평가하기 화면: 기간이 지나면 모두 CLOSED(이미 평가한 사람은 REVIEWED), 팀원 아니면 403")
        void targetsClosed() {
            Long old = projectWithTeam(NOW.minusDays(60), NOW.minusDays(20));

            ReviewTargetsResponse response = reviewService.targets(a, old);

            assertThat(response.open()).isFalse();
            assertThat(response.targets()).extracting(ReviewTargetsResponse.Target::status).containsOnly(Status.CLOSED);
            assertError(() -> reviewService.targets(outsider, projectId), ReviewErrorCode.NOT_TEAM_MEMBER);
        }

        @Test
        @DisplayName("마이페이지: 평가할 사람이 남은 기간 안의 완료 프로젝트만, 마감이 가까운 순")
        void requests() {
            Long older = projectWithTeam(NOW.minusDays(40), NOW.minusDays(10));
            projectWithTeam(NOW.minusDays(60), NOW.minusDays(20));   // 기간 지남 → 안 나옴
            reviewService.write(a, projectId, praise(b, CLEAN_CODE));

            assertThat(reviewService.requests(a))
                    .extracting(ReviewRequestResponse::projectId, ReviewRequestResponse::remaining)
                    .containsExactly(tuple(older, 2), tuple(projectId, 1));   // late는 7일 미만이라 안 셈

            reviewService.write(a, projectId, praise(leader, CLEAN_CODE));
            assertThat(reviewService.requests(a)).extracting(ReviewRequestResponse::projectId).containsExactly(older);
            assertThat(reviewService.requests(outsider)).isEmpty();
        }

        @Test
        @DisplayName("프로필 온도: 칭찬 상위 3개, 평가 3건 미만 안내, 완료한 프로젝트 수")
        void temperature() {
            Long other = projectWithTeam(NOW.minusDays(40), NOW.minusDays(1));
            reviewService.write(a, projectId, praise(b, CLEAN_CODE, GOOD_DOCS, ON_TIME));
            reviewService.write(leader, projectId, praise(b, CLEAN_CODE, GOOD_DOCS));
            reviewService.write(a, other, new ReviewCreateRequest(b, Set.of(CLEAN_CODE, QUICK_REPLY), Set.of(SLOW_REPLY)));
            em.flush();
            em.clear();

            TemperatureResponse response = temperatureService.get(a, b);

            assertThat(response.temperature()).isEqualByComparingTo("37.0");   // 36.5 + 0.3 + 0.2 + (0.2 − 0.2)
            assertThat(response.reviewCount()).isEqualTo(3);
            assertThat(response.fewReviews()).isFalse();
            assertThat(response.completedProjectCount()).isEqualTo(2);
            assertThat(response.topPraises())
                    .extracting(KeywordCount::code, KeywordCount::count)
                    .containsExactly(tuple("CLEAN_CODE", 3L), tuple("GOOD_DOCS", 2L), tuple("ON_TIME", 1L));  // 횟수가 같으면 이름순
            assertThat(response.regrets()).isNull();   // 남의 프로필에는 아쉬움을 안 보여 줌
        }

        @Test
        @DisplayName("프로필 온도: 아쉬움 횟수는 본인에게만, 평가 3건 미만이면 fewReviews")
        void temperatureSelf() {
            reviewService.write(a, projectId, new ReviewCreateRequest(b, Set.of(), Set.of(SLOW_REPLY)));

            TemperatureResponse response = temperatureService.get(b, b);

            assertThat(response.fewReviews()).isTrue();
            assertThat(response.regrets()).extracting(KeywordCount::code, KeywordCount::count)
                    .containsExactly(tuple("SLOW_REPLY", 1L));
            assertError(() -> temperatureService.get(a, 999_999L),
                    com.commitmate.backend.user.UserErrorCode.USER_NOT_FOUND);
        }
    }
}
