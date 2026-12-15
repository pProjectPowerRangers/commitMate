package com.commitmate.backend.project.review;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectCompletedEvent;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.review.dto.ReviewCreateRequest;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.commitmate.backend.project.review.PraiseKeyword.*;
import static com.commitmate.backend.project.review.RegretKeyword.MISSES_DEADLINES;
import static com.commitmate.backend.skill.SkillCategory.BACKEND;
import static com.commitmate.backend.skill.SkillCategory.FRONTEND;

/**
 * 협업 온도 시연용 시드 (B-8, 상세 설계 4장 "완료된 프로젝트와 평가를 시드 데이터로 넣어 두고,
 * 현장에서는 프로젝트를 완료 처리 → 평가 → 온도 변화를 직접 보여준다").
 *
 * <p>새 계정은 만들지 않고 사용자 시드(A-5, Order 3)의 계정을 팀원으로 쓴다 → 시드 사용자 수(34명)는 그대로.
 *
 * <h3>① 완료된 프로젝트 "스터디 출석 체크 봇" (3일 전 완료, 팀원 모두 40일 전 합류)</h3>
 * <pre>
 * 황태준(demo-b, 팀장) ← 도우주 칭찬 2 · 김민서 칭찬 3 · 이준호 칭찬 1
 *                      = 36.5 + 0.2(완료) + 0.6 = 37.3℃, 평가 3건 (상세 설계 4장 계산 예시와 같음)
 * 도우주(demo-a)       ← 황태준 칭찬 3          = 36.5 + 0.2 + 0.3 = 37.0℃, 평가 1건 → "아직 협업 기록이 적어요"
 * 김민서(user01)       ← 황태준 칭찬 1·아쉬움 1  = 36.5 + 0.2 + 0.1 − 0.2 = 36.6℃
 * 이준호(user02)       평가 없음                 = 36.7℃
 * </pre>
 * 도우주는 김민서·이준호를 아직 평가하지 않았다 → 도우주로 로그인하면 마이페이지 "평가할 팀원"에 뜨고, 바로 평가해 볼 수 있다.
 * 지원자 탭 시연(demo-a·demo-b 지원) 때 카드에 37.0℃·37.3℃가 보인다.
 *
 * <h3>② 진행 중인 프로젝트 "자취생 장보기 가계부" (팀원 모두 10일 전 합류)</h3>
 * 팀장 박서윤(user03)으로 로그인 → 관리 화면에서 "완료" → 팀원 평가 → 정하준(user04)·최유진(user05) 온도가 바뀌는 것을 보여 준다.
 *
 * <p>평가가 하나라도 있으면 아무것도 하지 않는다 → 서버를 다시 켜도 두 번 들어가지 않는다.
 * 필요한 시드 계정이 없으면(사용자 시드가 꺼진 환경) 건너뛴다. 전체가 한 트랜잭션이라 중간에 실패하면 아무것도 남지 않는다.
 * 평가는 실제 API와 같은 ReviewService.write()로 넣는다 → 규칙(14일·7일·키워드 수)과 온도 계산이 시연 때와 똑같다.
 */
@Component
@Order(4)   // 기술(1) → 프로젝트(2) → 사용자(3) 시드 다음
@RequiredArgsConstructor
public class ReviewDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ReviewDataInitializer.class);
    static final String EMAIL_DOMAIN = "@seed.commitmate.dev";

    static final String COMPLETED_TITLE = "스터디 출석 체크 봇";
    static final String IN_PROGRESS_TITLE = "자취생 장보기 가계부";

    private final PeerReviewRepository reviewRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final SkillRepository skillRepository;
    private final TeamService teamService;
    private final ReviewService reviewService;
    private final CollabTemperatureService temperatureService;
    private final Clock clock;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (reviewRepository.count() > 0) {
            return;
        }
        Map<String, User> users = new HashMap<>();
        for (String id : new String[]{"demo-a", "demo-b", "user01", "user02", "user03", "user04", "user05"}) {
            Optional<User> user = userRepository.findByEmail(id + EMAIL_DOMAIN);
            if (user.isEmpty()) {
                log.info("협업 온도 시드를 건너뜁니다: 시드 계정 {}이 없습니다", id);
                return;
            }
            users.put(id, user.get());
        }

        LocalDateTime now = LocalDateTime.now(clock);
        completedProject(users, now);
        inProgressProject(users, now);
    }

    /** ① 3일 전에 완료된 프로젝트 + 평가 5건 */
    private void completedProject(Map<String, User> u, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        Project project = project(u.get("demo-b"), COMPLETED_TITLE,
                "디스코드 스터디 방에서 출석을 체크하고 주간 통계를 보내 주는 봇입니다. Spring Boot 서버와 React 관리 화면을 만들었어요.",
                today.minusDays(45), today.minusDays(40), today.minusDays(3));
        LocalDateTime joinedAt = now.minusDays(40);
        open(project, u.get("demo-b"), BACKEND, joinedAt);
        join(project, u.get("demo-a"), FRONTEND, joinedAt);
        join(project, u.get("user01"), BACKEND, joinedAt);
        join(project, u.get("user02"), FRONTEND, joinedAt);
        complete(project, now.minusDays(3));

        Long pid = project.getId();
        review(pid, u.get("demo-a"), u.get("demo-b"), Set.of(FINISHES_TASKS, CAREFUL_CODE_REVIEW), Set.of());
        review(pid, u.get("user01"), u.get("demo-b"), Set.of(FINISHES_TASKS, PROBLEM_SOLVER, GOOD_DOCS), Set.of());
        review(pid, u.get("user02"), u.get("demo-b"), Set.of(FINISHES_TASKS), Set.of());
        review(pid, u.get("demo-b"), u.get("demo-a"), Set.of(QUICK_REPLY, GOOD_MOOD, FAST_LEARNER), Set.of());
        review(pid, u.get("demo-b"), u.get("user01"), Set.of(CLEAN_CODE), Set.of(MISSES_DEADLINES));
    }

    /** ② 진행 중인 프로젝트. 10일 전에 다 같이 합류 → 완료하면 바로 서로 평가할 수 있다 */
    private void inProgressProject(Map<String, User> u, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        Project project = project(u.get("user03"), IN_PROGRESS_TITLE,
                "같이 사는 친구들과 장 본 내역을 나누고 정산하는 웹 서비스입니다. 시연 때 \"완료\"를 눌러 평가 흐름을 보여 줍니다.",
                today.minusDays(12), today.minusDays(10), today.plusDays(20));
        LocalDateTime joinedAt = now.minusDays(10);
        open(project, u.get("user03"), BACKEND, joinedAt);
        join(project, u.get("user04"), BACKEND, joinedAt);
        join(project, u.get("user05"), FRONTEND, joinedAt);
        project.close();
        project.start();
    }

    // ───────────── 도우미 ─────────────

    /** 백엔드 2·프론트엔드 2자리, Java·Spring Boot·React 필수 r2 */
    private Project project(User leader, String title, String description,
                            LocalDate deadline, LocalDate startDate, LocalDate endDate) {
        Project project = Project.builder()
                .leaderId(leader.getId())
                .title(title)
                .description(description)
                .fields(Set.of(ProjectField.WEB))
                .deadline(deadline)
                .startDate(startDate)
                .endDate(endDate)
                .weeklyHours(8)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(BACKEND, 2);
        project.addRole(FRONTEND, 2);
        project.addSkill(skill("Java").getId(), true, 2);
        project.addSkill(skill("Spring Boot").getId(), true, 2);
        project.addSkill(skill("React").getId(), true, 2);
        return project;
    }

    /** 프로젝트 등록과 같은 순서 (ProjectDataInitializer.open) + 팀장 합류 시각을 과거로 */
    private void open(Project project, User leader, SkillCategory leaderRole, LocalDateTime joinedAt) {
        project.validateHasMandatorySkill();
        project.assignLeaderRole(leaderRole);
        projectRepository.save(project);
        teamService.createTeam(project, leader.getId(), leaderRole, joinedAt);
    }

    /** 승인과 같은 순서: 자리 채움 → 팀원 추가 */
    private void join(Project project, User member, SkillCategory role, LocalDateTime joinedAt) {
        project.findRole(role).orElseThrow().increaseFilled();
        teamService.addMember(project.getId(), member.getId(), role, joinedAt);
    }

    /** 상태 변경 API와 같은 결과: 마감 → 시작 → 완료 + 팀원 전원 +0.2 (완료 시각만 과거로) */
    private void complete(Project project, LocalDateTime completedAt) {
        project.close();
        project.start();
        project.complete(completedAt);
        temperatureService.onProjectCompleted(new ProjectCompletedEvent(project.getId(), completedAt));
    }

    private void review(Long projectId, User reviewer, User reviewee,
                        Set<PraiseKeyword> praises, Set<RegretKeyword> regrets) {
        reviewService.write(reviewer.getId(), projectId, new ReviewCreateRequest(reviewee.getId(), praises, regrets));
    }

    private Skill skill(String name) {
        return skillRepository.findAll().stream()
                .filter(s -> s.getName().equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("기술 시드에 없는 기술입니다: " + name));
    }
}
