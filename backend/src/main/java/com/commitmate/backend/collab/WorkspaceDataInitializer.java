package com.commitmate.backend.collab;

import com.commitmate.backend.application.ApplicationService;
import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.notification.NotificationService;
import com.commitmate.backend.notification.NotificationType;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectCompletedEvent;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.review.CollabTemperatureService;
import com.commitmate.backend.project.review.PraiseKeyword;
import com.commitmate.backend.project.review.ReviewService;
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
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.commitmate.backend.project.review.PraiseKeyword.*;
import static com.commitmate.backend.skill.SkillCategory.AI_DATA;
import static com.commitmate.backend.skill.SkillCategory.BACKEND;
import static com.commitmate.backend.skill.SkillCategory.DEVOPS;
import static com.commitmate.backend.skill.SkillCategory.FRONTEND;
import static com.commitmate.backend.skill.SkillCategory.PLANNING;
import static com.commitmate.backend.skill.SkillCategory.UI_UX;

/**
 * 협업 공간 시연용 시드 (F9·F14). 시연 영상은 demo-a(도우주) 계정 하나로 찍으므로 도우주 기준으로 꾸민다.
 * 새 계정은 만들지 않고 사용자 시드(A-5)의 계정을 쓴다. 도우주의 프로필은 건드리지 않는다 (매칭 예시 숫자가 바뀌지 않게).
 *
 * <h3>① 도우주가 팀장인 "캠퍼스 공간 예약 서비스" (진행 중, 16일 전 합류, 5명)</h3>
 * 팀장이라서 모임 시간 고르기·진행 단계 옮기기까지 도우주 계정 하나로 보여 줄 수 있다.
 * <ul>
 *   <li>팀원: 도우주(프론트엔드·팀장), 장민재 user06(백엔드), 김태윤 user10(프론트엔드), 권나연 user20(데브옵스), 남윤아 user27(UI/UX)</li>
 *   <li>가능 시간: 화 20~22시 4명, 토 14~16시 4명(도우주만 빔), 목 19~21시 3명 …
 *       → 처음엔 화요일이 추천 1순위이고 모임 시간도 화 20~22시.
 *       시연에서 도우주가 토 14~16시를 칠하면 토요일이 <b>5명 전원</b>으로 1순위가 되고, 모임 시간을 토요일로 바꾼다.</li>
 *   <li>진행 단계: 기본 6단계 중 "개발". 할 일 18개(완료 6·진행 중 5·할 일 7), 마감일은 오늘 기준으로 흩어 둔다.</li>
 *   <li>링크 7개, 팀원마다 하나 이상.</li>
 *   <li>이번 주 체크인: 월요일 ~ 어제는 날마다 2~4명. 오늘은 지난 시각만 넣고 <b>도우주는 비워 둔다</b> (시연에서 직접 누른다).</li>
 * </ul>
 *
 * <h3>② 도우주가 팀원인 "자취방 가구 나눔 앱" (모집 중, 18일 전 합류, 3명)</h3>
 * 협업 공간 목록이 한 칸만 있지 않게, 알림 종에 읽지 않은 승인 알림이 보이게. 도우주는 가능 시간을 아직 안 적었다.
 * 목록은 최근 합류 먼저라서 ①보다 먼저 합류한 것으로 넣는다 → ①이 맨 위.
 *
 * <h3>③ 도우주가 함께 끝낸 프로젝트 4개 + 평가 15건 (협업 온도)</h3>
 * 협업 온도 시드(ReviewDataInitializer)의 1건(37.0℃)에 더해, 최근 2주 안에 완료된 프로젝트 4개에서 팀원 전원이 도우주를
 * 칭찬 3개씩(평가 한 건이 올릴 수 있는 최대 +0.3) 평가한다. 평가는 완료 후 14일 안에만 쓸 수 있어서 완료일을 모두 2주 안에 둔다.
 * <pre>
 * "동아리 홍보 페이지 빌더" (11일 전 완료): 박건우 user12 · 송재원 user08 · 양하람 user28
 * "학식 메뉴 추천 봇"       (9일 전 완료):  서예진 user22 · 정예은 user13 · 신동현 user19 · 유다인 user24
 * "졸업 작품 전시 안내 앱"  (6일 전 완료):  고은채 user26 · 류지아 user09 · 노현수 user23 · 심재현 user30
 * "전공책 중고 거래 웹"     (4일 전 완료):  임하윤 user17 · 조은서 user15 · 백승민 user21 · 진우성 user25
 * 도우주 = 37.0 + 완료 0.2×4 + 칭찬 45×0.1 = 42.3℃, 평가 16건
 * </pre>
 * 평가는 실제 API와 같은 ReviewService.write()로 넣는다 (14일·7일·키워드 규칙과 온도 계산이 같다).
 * 도우주도 두 팀 팀원을 모두 평가해 둔다 → 마이페이지 "평가할 팀원"에는 협업 온도 시드의 김민서·이준호만 남는다.
 * 완료 프로젝트도 협업 공간 목록에 보이지만 오래전 합류라 ①·② 아래에 놓인다.
 *
 * <h3>④ 도우주가 팀장인 모집 중 "캠퍼스 분실물 찾기 서비스" + 지원자 9명</h3>
 * "매칭 점수가 높아도 팀에 겹치는 사람은 기여도가 낮고, 매칭이 낮아 보여도 팀의 빈 곳을 채우는 사람이 있다"를 보여 주는 프로젝트.
 * 팀은 도우주(React 3·Java 1·Docker 2) + 주현서 demo-leader(Java 3·Spring Boot 3). 요구 기술은 Java·Spring Boot·React 필수 r2,
 * Docker 필수 r3, AWS·TypeScript 우대 r2 → 지금 팀 커버리지 79, 빈 곳은 Docker 3·AWS·TypeScript.
 * <pre>
 * 지원자        매칭  기여도
 * 이준호 user02  74    0    ← 매칭 1등이지만 현서와 겹침
 * 황태준 demo-b  70    0
 * 김민서 user01  66    0
 * 강시우 user14  57   33
 * 박서윤 user03  56    0
 * 권나연 user20  44   33
 * 최유진 user05  44   33
 * 김서연 demo-c  38    0
 * 신동현 user19  35  100    ← 매칭 꼴찌(분야 INFRA·평일)지만 빈 곳을 전부 채워 기여도 1등 (TypeScript 2를 이 시드에서 추가)
 * </pre>
 * 지원은 실제 API와 같은 ApplicationService.apply()로 넣는다 → 도우주에게 "새 지원" 알림도 같이 생긴다.
 *
 * <p>①이 이미 있으면 다시 만들지 않는다. 단, 체크인은 "이번 주"가 지나면 비어 버리므로
 * 서버를 켤 때마다 이번 주 빈 날을 채운다 (이미 있는 날은 그대로). 할 일 마감일은 처음 넣은 날 기준이라
 * 촬영 전에는 DB를 비우고 다시 넣는 것을 권한다 (docs/demo-checklist.md).
 * 필요한 시드 계정이 없으면(사용자 시드가 꺼진 환경) 건너뛴다. 전체가 한 트랜잭션이다.
 */
@Component
@Order(5)   // 기술(1) → 프로젝트(2) → 사용자(3) → 협업 온도(4) 시드 다음
@RequiredArgsConstructor
public class WorkspaceDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceDataInitializer.class);
    static final String EMAIL_DOMAIN = "@seed.commitmate.dev";

    static final String MAIN_TITLE = "캠퍼스 공간 예약 서비스";
    static final String NEW_TEAM_TITLE = "자취방 가구 나눔 앱";
    static final String RECRUITING_TITLE = "캠퍼스 분실물 찾기 서비스";

    /** 시연 계정과 메인 팀 팀원. 순서는 체크인 시각을 흩어 놓는 데만 쓴다 */
    static final List<String> MAIN_MEMBERS = List.of("demo-a", "user06", "user10", "user20", "user27");

    /**
     * 요일(월=0)별 체크인하는 사람. 도우주는 오늘이 무슨 요일이든 오늘은 빼고 넣는다.
     */
    static final Map<Integer, List<String>> CHECK_INS = Map.of(
            0, List.of("user06", "user10", "user20", "demo-a"),
            1, List.of("user06", "user27", "demo-a", "user10"),
            2, List.of("user06", "user10", "user20"),
            3, List.of("user06", "demo-a", "user20", "user27"),
            4, List.of("user10", "user06", "demo-a"),
            5, List.of("user27", "user06"),
            6, List.of("user20", "demo-a"));

    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final SkillRepository skillRepository;
    private final TeamService teamService;
    private final NotificationService notificationService;
    private final ReviewService reviewService;
    private final ApplicationService applicationService;
    private final CollabTemperatureService temperatureService;
    private final TeamLinkRepository linkRepository;
    private final LinkCategoryRepository linkCategoryRepository;
    private final AttendanceRepository attendanceRepository;
    private final MemberAvailabilityRepository availabilityRepository;
    private final TeamMeetingRepository meetingRepository;
    private final ProjectProgressRepository progressRepository;
    private final TeamTaskRepository taskRepository;
    private final Clock clock;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Map<String, User> users = new HashMap<>();
        for (String id : List.of("demo-a", "user06", "user10", "user20", "user27", "user29", "user07",
                "user12", "user08", "user28", "user26", "user09", "user23", "user30",
                "user22", "user13", "user19", "user24", "user17", "user15", "user21", "user25",
                "demo-leader", "demo-b", "demo-c", "user01", "user02", "user03", "user05", "user14", "user19")) {
            Optional<User> user = userRepository.findByEmail(id + EMAIL_DOMAIN);
            if (user.isEmpty()) {
                log.info("협업 공간 시드를 건너뜁니다: 시드 계정 {}이 없습니다", id);
                return;
            }
            users.put(id, user.get());
        }

        LocalDateTime now = LocalDateTime.now(clock);
        Project main = findMainProject(users.get("demo-a")).orElse(null);
        if (main == null) {
            main = mainTeam(users, now);
            newTeam(users, now);
            finishedTeams(users, now);
            recruitingProject(users, now);
        }
        fillThisWeekCheckIns(main.getId(), users, now);
    }

    private Optional<Project> findMainProject(User leader) {
        return projectRepository.findByLeaderIdOrderByCreatedAtDescIdDesc(leader.getId()).stream()
                .filter(p -> p.getTitle().equals(MAIN_TITLE))
                .findFirst();
    }

    // ───────────── ① 메인 팀 ─────────────

    private Project mainTeam(Map<String, User> u, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        Project project = Project.builder()
                .leaderId(u.get("demo-a").getId())
                .title(MAIN_TITLE)
                .description("강의실·스터디룸·동아리방 빈 시간을 한눈에 보고 바로 예약하는 학교 공간 예약 서비스입니다. "
                        + "React 화면과 Spring Boot API로 만들고, Docker로 배포해요.")
                .fields(Set.of(ProjectField.WEB))
                .deadline(today.minusDays(17))
                .startDate(today.minusDays(16))
                .endDate(today.plusDays(30))
                .weeklyHours(8)
                .timeSlots(Set.of(TimeSlot.WEEKDAY_EVENING, TimeSlot.WEEKEND))
                .build();
        project.addRole(FRONTEND, 2);
        project.addRole(BACKEND, 1);
        project.addRole(DEVOPS, 1);
        project.addRole(UI_UX, 1);
        project.addSkill(skill("React"), true, 2);
        project.addSkill(skill("Spring Boot"), true, 2);
        project.addSkill(skill("Docker"), false, 2);
        project.addSkill(skill("Figma"), false, 2);

        LocalDateTime joinedAt = now.minusDays(16);
        open(project, u.get("demo-a"), FRONTEND, joinedAt);
        join(project, u.get("user06"), BACKEND, joinedAt);
        join(project, u.get("user10"), FRONTEND, joinedAt);
        join(project, u.get("user20"), DEVOPS, joinedAt);
        join(project, u.get("user27"), UI_UX, joinedAt);
        project.close();
        project.start();

        Long pid = project.getId();
        Long doa = u.get("demo-a").getId();
        Long minjae = u.get("user06").getId();
        Long taeyun = u.get("user10").getId();
        Long nayeon = u.get("user20").getId();
        Long yuna = u.get("user27").getId();

        // 가능 시간 (요일: 월=0 … 일=6). 도우주는 토요일을 비워 둔다 → 시연에서 칠한다
        availability(pid, doa, now, slots(0, 21, 23), slots(1, 20, 22), slots(2, 20, 22), slots(6, 15, 17));
        availability(pid, minjae, now, slots(1, 20, 22), slots(3, 19, 21), slots(5, 14, 18), slots(6, 15, 17));
        availability(pid, taeyun, now, slots(0, 21, 23), slots(1, 20, 22), slots(3, 19, 21), slots(5, 13, 16));
        availability(pid, nayeon, now, slots(1, 19, 22), slots(2, 20, 22), slots(3, 19, 21), slots(5, 14, 16));
        availability(pid, yuna, now, slots(4, 20, 22), slots(5, 14, 17), slots(6, 14, 18));
        meetingRepository.save(new TeamMeeting(pid, 20, 22,   // 매주 화 20~22시
                project.getStartDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.TUESDAY)), null, doa, now.minusDays(10)));

        progressRepository.save(new ProjectProgress(pid, ProjectProgress.DEFAULT_STAGES, 3, doa, now.minusDays(2))); // 개발

        // 링크: 팀원마다 하나 이상
        Long dev = linkCategoryRepository.save(new LinkCategory(pid, "개발")).getId();
        Long design = linkCategoryRepository.save(new LinkCategory(pid, "디자인")).getId();
        Long docs = linkCategoryRepository.save(new LinkCategory(pid, "기획·문서")).getId();
        Long talk = linkCategoryRepository.save(new LinkCategory(pid, "소통")).getId();
        linkRepository.save(new TeamLink(pid, "GitHub 저장소", "https://github.com/pProjectPowerRangers/commitMate", dev, minjae));
        linkRepository.save(new TeamLink(pid, "Figma 디자인", "https://www.figma.com/design/campus-space", design, yuna));
        linkRepository.save(new TeamLink(pid, "기획서 및 PRD", "https://claude.ai/artifact/JXr5TXAKgVTh5CPcgrDqxo#ed8fe0ab-046f", docs, doa));
        linkRepository.save(new TeamLink(pid, "Notion 회의록", "https://www.notion.so/campus-space-team", docs, doa));
        linkRepository.save(new TeamLink(pid, "API 명세 (Swagger)", "https://api.campus-space.dev/swagger-ui", dev, minjae));
        linkRepository.save(new TeamLink(pid, "Discord 채널", "https://discord.com/channels/1574609143464198295/1575831327591370852", talk, taeyun));
        linkRepository.save(new TeamLink(pid, "배포 주소", "https://commitmate.duckdns.org", dev, nayeon));

        // 할 일: 완료 6 · 진행 중 5 · 할 일 7 (마감일은 오늘 기준)
        task(pid, "요구사항 정의서 작성", doa, today.minusDays(12), doa, TaskStatus.DONE);
        task(pid, "화면 설계·와이어프레임", yuna, today.minusDays(9), yuna, TaskStatus.DONE);
        task(pid, "ERD·DB 설계", minjae, today.minusDays(8), minjae, TaskStatus.DONE);
        task(pid, "개발 환경·CI 세팅", nayeon, today.minusDays(6), nayeon, TaskStatus.DONE);
        task(pid, "로그인·회원가입 화면", taeyun, today.minusDays(3), taeyun, TaskStatus.DONE);
        task(pid, "공간 목록 조회 API", minjae, today.minusDays(2), minjae, TaskStatus.DONE);

        task(pid, "메인 화면 구현", doa, today.plusDays(1), doa, TaskStatus.IN_PROGRESS);
        task(pid, "예약 생성 API", minjae, today.plusDays(2), doa, TaskStatus.IN_PROGRESS);
        task(pid, "예약 달력 컴포넌트", taeyun, today.plusDays(3), taeyun, TaskStatus.IN_PROGRESS);
        task(pid, "디자인 시스템 정리", yuna, today.plusDays(4), yuna, TaskStatus.IN_PROGRESS);
        task(pid, "자동 배포 파이프라인", nayeon, today.plusDays(5), nayeon, TaskStatus.IN_PROGRESS);

        task(pid, "예약 화면 구현", doa, today.plusDays(6), doa, TaskStatus.TODO);
        task(pid, "관리자 예약 승인 API", minjae, today.plusDays(8), minjae, TaskStatus.TODO);
        task(pid, "예약 알림 연동", taeyun, today.plusDays(9), doa, TaskStatus.TODO);
        task(pid, "모니터링 대시보드", nayeon, today.plusDays(10), nayeon, TaskStatus.TODO);
        task(pid, "사용성 테스트 준비", yuna, today.plusDays(12), yuna, TaskStatus.TODO);
        task(pid, "중간 발표 자료", doa, today.plusDays(13), doa, TaskStatus.TODO);
        task(pid, "README 정리", null, null, taeyun, TaskStatus.TODO);
        return project;
    }

    // ───────────── ② 막 합류한 팀 ─────────────

    private void newTeam(Map<String, User> u, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        Project project = Project.builder()
                .leaderId(u.get("user29").getId())
                .title(NEW_TEAM_TITLE)
                .description("이사·졸업 때 버리기 아까운 가구를 같은 동네 자취생끼리 나누는 앱입니다. "
                        + "React와 Spring Boot로 만들어요.")
                .fields(Set.of(ProjectField.WEB))
                .deadline(today.plusDays(5))
                .startDate(today.plusDays(7))
                .endDate(today.plusDays(50))
                .weeklyHours(6)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(PLANNING, 1);
        project.addRole(BACKEND, 1);
        project.addRole(FRONTEND, 1);
        project.addRole(UI_UX, 1);   // 아직 한 자리 남음 → 모집 중
        project.addSkill(skill("React"), true, 2);
        project.addSkill(skill("Spring Boot"), true, 2);

        // 협업 공간 목록은 최근 합류 먼저 → 메인 팀(16일 전)보다 먼저 합류한 것으로 해서 메인 팀이 맨 위에 오게
        open(project, u.get("user29"), PLANNING, now.minusDays(22));
        join(project, u.get("user07"), BACKEND, now.minusDays(20));
        join(project, u.get("demo-a"), FRONTEND, now.minusDays(18));

        Long pid = project.getId();
        Long leader = u.get("user29").getId();
        Long sohee = u.get("user07").getId();
        availability(pid, leader, now, slots(5, 13, 17), slots(6, 14, 17));
        availability(pid, sohee, now, slots(5, 14, 18), slots(2, 20, 22));
        linkRepository.save(new TeamLink(pid, "기획 문서", "https://www.notion.so/furniture-share", null, leader));
        linkRepository.save(new TeamLink(pid, "GitHub 저장소", "https://github.com/furniture-share/app", null, sohee));
        task(pid, "서비스 흐름도 정리", leader, today.plusDays(3), leader, TaskStatus.IN_PROGRESS);
        task(pid, "나눔 글 API 설계", sohee, today.plusDays(6), sohee, TaskStatus.TODO);
        task(pid, "첫 회의 시간 정하기", null, today.plusDays(1), leader, TaskStatus.TODO);

        // 실제 승인 때와 같은 문장 (NotificationEventListener.approvedMessage). 읽지 않은 상태로 남는다
        notificationService.notify(u.get("demo-a").getId(), NotificationType.APPLICATION_APPROVED,
                "**%s** 지원이 승인됐어요. 팀에 합류했어요!".formatted(NEW_TEAM_TITLE), pid);
    }

    // ───────────── ③ 함께 끝낸 프로젝트 + 평가 ─────────────

    private void finishedTeams(Map<String, User> u, LocalDateTime now) {
        User doa = u.get("demo-a");

        Project club = finishedProject(u.get("user12"), "동아리 홍보 페이지 빌더",
                "동아리마다 모집 공고·활동 사진·지원 링크를 한 페이지로 만들어 주는 웹 서비스입니다.",
                now.minusDays(60), now.minusDays(11));
        LocalDateTime clubJoined = now.minusDays(60);
        open(club, u.get("user12"), FRONTEND, clubJoined);
        join(club, doa, FRONTEND, clubJoined);
        join(club, u.get("user08"), BACKEND, clubJoined);
        join(club, u.get("user28"), UI_UX, clubJoined);
        complete(club, now.minusDays(11));
        review(club, u.get("user12"), doa, FINISHES_TASKS, QUICK_REPLY, CLEAN_CODE);
        review(club, u.get("user08"), doa, CAREFUL_CODE_REVIEW, FINISHES_TASKS, ON_TIME);
        review(club, u.get("user28"), doa, GOOD_MOOD, QUICK_REPLY, GOOD_IDEAS);
        review(club, doa, u.get("user12"), FINISHES_TASKS, GOOD_DOCS);
        review(club, doa, u.get("user08"), PROBLEM_SOLVER, ON_TIME);
        review(club, doa, u.get("user28"), GOOD_IDEAS, GOOD_MOOD);

        Project expo = finishedProject(u.get("user26"), "졸업 작품 전시 안내 앱",
                "졸업 작품 전시회의 작품 위치·소개·관람 동선을 안내하고, 관람객 투표를 받는 웹 서비스입니다.",
                now.minusDays(50), now.minusDays(6));
        LocalDateTime expoJoined = now.minusDays(50);
        open(expo, u.get("user26"), UI_UX, expoJoined);
        join(expo, doa, FRONTEND, expoJoined);
        join(expo, u.get("user09"), BACKEND, expoJoined);
        join(expo, u.get("user23"), AI_DATA, expoJoined);
        join(expo, u.get("user30"), PLANNING, expoJoined);
        complete(expo, now.minusDays(6));
        review(expo, u.get("user26"), doa, FINISHES_TASKS, CLEAN_CODE, FAST_LEARNER);
        review(expo, u.get("user09"), doa, QUICK_REPLY, ON_TIME, CLEAN_CODE);
        review(expo, u.get("user23"), doa, PROBLEM_SOLVER, GOOD_MOOD, FINISHES_TASKS);
        review(expo, u.get("user30"), doa, QUICK_REPLY, GOOD_DOCS, GOOD_MOOD);
        review(expo, doa, u.get("user26"), GOOD_IDEAS, CAREFUL_CODE_REVIEW);
        review(expo, doa, u.get("user09"), FINISHES_TASKS, QUICK_REPLY);
        review(expo, doa, u.get("user23"), PROBLEM_SOLVER, FAST_LEARNER);
        review(expo, doa, u.get("user30"), GOOD_DOCS, ON_TIME);

        Project menu = finishedProject(u.get("user22"), "학식 메뉴 추천 봇",
                "오늘 학식 메뉴를 모아 보여 주고, 학생들의 평점으로 메뉴를 추천해 주는 웹 서비스입니다.",
                now.minusDays(45), now.minusDays(9));
        LocalDateTime menuJoined = now.minusDays(45);
        open(menu, u.get("user22"), AI_DATA, menuJoined);
        join(menu, doa, FRONTEND, menuJoined);
        join(menu, u.get("user13"), FRONTEND, menuJoined);
        join(menu, u.get("user19"), DEVOPS, menuJoined);
        join(menu, u.get("user24"), AI_DATA, menuJoined);
        complete(menu, now.minusDays(9));
        review(menu, u.get("user22"), doa, QUICK_REPLY, FINISHES_TASKS, GOOD_IDEAS);
        review(menu, u.get("user13"), doa, CAREFUL_CODE_REVIEW, CLEAN_CODE, GOOD_MOOD);
        review(menu, u.get("user19"), doa, QUICK_REPLY, ON_TIME, FINISHES_TASKS);
        review(menu, u.get("user24"), doa, GOOD_MOOD, FAST_LEARNER, QUICK_REPLY);
        review(menu, doa, u.get("user22"), GOOD_IDEAS, GOOD_DOCS);
        review(menu, doa, u.get("user13"), CLEAN_CODE, QUICK_REPLY);
        review(menu, doa, u.get("user19"), PROBLEM_SOLVER, ON_TIME);
        review(menu, doa, u.get("user24"), FAST_LEARNER, GOOD_MOOD);

        Project books = finishedProject(u.get("user17"), "전공책 중고 거래 웹",
                "같은 학교 학생끼리 전공책을 사고팔고, 강의 이름으로 책을 찾을 수 있는 웹 서비스입니다.",
                now.minusDays(48), now.minusDays(4));
        LocalDateTime booksJoined = now.minusDays(48);
        open(books, u.get("user17"), FRONTEND, booksJoined);
        join(books, doa, FRONTEND, booksJoined);
        join(books, u.get("user15"), FRONTEND, booksJoined);
        join(books, u.get("user21"), DEVOPS, booksJoined);
        join(books, u.get("user25"), AI_DATA, booksJoined);
        complete(books, now.minusDays(4));
        review(books, u.get("user17"), doa, FINISHES_TASKS, QUICK_REPLY, PROBLEM_SOLVER);
        review(books, u.get("user15"), doa, GOOD_MOOD, FAST_LEARNER, GOOD_DOCS);
        review(books, u.get("user21"), doa, QUICK_REPLY, ON_TIME, CAREFUL_CODE_REVIEW);
        review(books, u.get("user25"), doa, FINISHES_TASKS, GOOD_MOOD, CLEAN_CODE);
        review(books, doa, u.get("user17"), FINISHES_TASKS, CLEAN_CODE);
        review(books, doa, u.get("user15"), GOOD_MOOD, FAST_LEARNER);
        review(books, doa, u.get("user21"), ON_TIME, GOOD_DOCS);
        review(books, doa, u.get("user25"), PROBLEM_SOLVER, GOOD_IDEAS);
    }

    /** 모집 마감 → 진행 → 완료까지 지난 프로젝트. 역할은 팀원 구성에 맞춰 넉넉히 연다 */
    private Project finishedProject(User leader, String title, String description,
                                    LocalDateTime startedAt, LocalDateTime completedAt) {
        Project project = Project.builder()
                .leaderId(leader.getId())
                .title(title)
                .description(description)
                .fields(Set.of(ProjectField.WEB))
                .deadline(startedAt.toLocalDate().minusDays(1))
                .startDate(startedAt.toLocalDate())
                .endDate(completedAt.toLocalDate())
                .weeklyHours(8)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(FRONTEND, 3);
        project.addRole(BACKEND, 1);
        project.addRole(UI_UX, 1);
        project.addRole(AI_DATA, 2);
        project.addRole(DEVOPS, 1);
        project.addRole(PLANNING, 1);
        project.addSkill(skill("React"), true, 2);
        project.addSkill(skill("Spring Boot"), true, 2);
        return project;
    }

    /** 상태 변경 API와 같은 결과: 마감 → 시작 → 완료 + 팀원 전원 +0.2 (ReviewDataInitializer.complete와 같다) */
    private void complete(Project project, LocalDateTime completedAt) {
        project.close();
        project.start();
        project.complete(completedAt);
        temperatureService.onProjectCompleted(new ProjectCompletedEvent(project.getId(), completedAt));
    }

    private void review(Project project, User reviewer, User reviewee, PraiseKeyword... praises) {
        reviewService.write(reviewer.getId(), project.getId(),
                new ReviewCreateRequest(reviewee.getId(), Set.of(praises), Set.of()));
    }

    // ───────────── ④ 모집 중 프로젝트 + 지원자 ─────────────

    private void recruitingProject(Map<String, User> u, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        Project project = Project.builder()
                .leaderId(u.get("demo-a").getId())
                .title(RECRUITING_TITLE)
                .description("학교 곳곳의 분실물을 사진과 위치로 등록하고, 주인이 바로 찾을 수 있게 알려 주는 웹 서비스입니다. "
                        + "화면은 우주, 서버는 현서가 맡고 있어요. Docker·AWS로 배포를 맡아 줄 팀원과 함께할 개발자를 찾아요.")
                .fields(Set.of(ProjectField.WEB))
                .deadline(today.plusDays(7))
                .startDate(today.plusDays(10))
                .endDate(today.plusDays(60))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKEND))
                .build();
        project.addRole(FRONTEND, 2);
        project.addRole(BACKEND, 2);
        project.addRole(DEVOPS, 1);
        project.addSkill(skill("Java"), true, 2);
        project.addSkill(skill("Spring Boot"), true, 2);
        project.addSkill(skill("React"), true, 2);
        project.addSkill(skill("Docker"), true, 3);
        project.addSkill(skill("AWS"), false, 2);
        project.addSkill(skill("TypeScript"), false, 2);
        // 목록 순서: 진행 중 팀·새 팀 다음 (목록은 내가 합류한 순서가 최근인 팀이 먼저)
        open(project, u.get("demo-a"), FRONTEND, now.minusDays(25));
        join(project, u.get("demo-leader"), BACKEND, now.minusDays(24));

        Long pid = project.getId();
        // 매칭은 높지만 팀(현서)과 기술이 겹쳐 기여도 0
        apply(u.get("user02"), pid, BACKEND, "Java·Spring Boot로 서비스를 여러 번 만들어 봤어요. 주 15시간까지 참여할 수 있어요.");
        apply(u.get("demo-b"), pid, BACKEND, "Spring Boot로 API 서버를 세 번 만들어 봤어요. 분실물 등록·검색 API를 맡고 싶어요.");
        apply(u.get("user01"), pid, BACKEND, "JPA로 게시판·검색 API를 만들어 봤어요. 분실물 검색 기능을 맡아 보고 싶어요.");
        apply(u.get("user03"), pid, BACKEND, "Spring은 아직 배우는 중이지만, 주말마다 꾸준히 참여할 수 있어요.");
        apply(u.get("demo-c"), pid, FRONTEND, "React를 배우고 있어요. 작은 화면부터 맡아서 함께 만들어 보고 싶어요.");
        // 매칭은 중간, 팀에 없는 TypeScript·AWS를 조금 채움
        apply(u.get("user14"), pid, FRONTEND, "Next.js와 TypeScript로 화면을 여러 번 만들었어요. 사진 업로드 화면을 맡고 싶어요.");
        apply(u.get("user20"), pid, DEVOPS, "AWS에 서비스를 올려 본 경험이 있어요. 평일 저녁에 배포 작업을 맡을 수 있어요.");
        apply(u.get("user05"), pid, BACKEND, "NestJS와 TypeScript를 주로 써요. Spring도 이번에 배워 보고 싶어요.");
        // 매칭은 가장 낮지만(분야·시간대가 다름) 팀의 빈 곳(Docker 3·AWS·TypeScript)을 전부 채움.
        // 사용자 시드의 신동현(Docker·Kubernetes·AWS·GitHub Actions)에 TypeScript 2를 더한다 (이 시드가 처음 들어갈 때 한 번만)
        User shin = u.get("user19");
        shin.addSkill(skill("TypeScript"), 2);
        userRepository.saveAndFlush(shin);
        apply(u.get("user19"), pid, DEVOPS, "Docker·Kubernetes·AWS로 배포 파이프라인을 만들어 봤어요. 배포는 제가 책임질게요.");
    }

    private void apply(User applicant, Long projectId, SkillCategory role, String motivation) {
        applicationService.apply(applicant.getId(), projectId, new ApplicationCreateRequest(role, motivation));
    }

    // ───────────── 이번 주 체크인 (서버를 켤 때마다) ─────────────

    /** 이번 주 월요일 ~ 오늘. 이미 있는 날은 건너뛴다. 오늘은 지금보다 이른 시각만, 도우주는 오늘 빼고 */
    private void fillThisWeekCheckIns(Long projectId, Map<String, User> u, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (LocalDate day = monday; !day.isAfter(today); day = day.plusDays(1)) {
            int dayIndex = day.getDayOfWeek().getValue() - 1;
            for (String id : CHECK_INS.get(dayIndex)) {
                if (day.equals(today) && id.equals("demo-a")) continue;
                LocalDateTime checkedAt = day.atTime(checkInHour(id, dayIndex), checkInMinute(id, dayIndex));
                if (checkedAt.isAfter(now)) continue;
                Long userId = u.get(id).getId();
                if (attendanceRepository.findByProjectIdAndUserIdAndAttendedOn(projectId, userId, day).isEmpty()) {
                    attendanceRepository.save(new Attendance(projectId, userId, checkedAt));
                }
            }
        }
    }

    /** 사람·요일마다 다른 체크인 시각 (9~21시). 날마다 같은 값이 나와서 다시 켜도 흔들리지 않는다 */
    static int checkInHour(String id, int dayIndex) {
        return 9 + (MAIN_MEMBERS.indexOf(id) * 5 + dayIndex * 3) % 13;
    }

    static int checkInMinute(String id, int dayIndex) {
        return (MAIN_MEMBERS.indexOf(id) * 17 + dayIndex * 7 + 5) % 60;
    }

    // ───────────── 도우미 ─────────────

    /** 프로젝트 등록과 같은 순서 + 팀장 합류 시각을 과거로 (ReviewDataInitializer.open과 같다) */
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

    private void availability(Long projectId, Long userId, LocalDateTime now, String... parts) {
        char[] merged = "0".repeat(MemberAvailability.LENGTH).toCharArray();
        for (String part : parts) {
            for (int i = 0; i < merged.length; i++) {
                if (part.charAt(i) == '1') merged[i] = '1';
            }
        }
        availabilityRepository.save(new MemberAvailability(projectId, userId, new String(merged), now.minusDays(3)));
    }

    /** dayOfWeek(월=0)의 [startHour, endHour) 칸만 1인 105글자 */
    static String slots(int dayOfWeek, int startHour, int endHour) {
        char[] cells = "0".repeat(MemberAvailability.LENGTH).toCharArray();
        for (int hour = startHour; hour < endHour; hour++) {
            cells[dayOfWeek * MemberAvailability.HOURS + (hour - MemberAvailability.FIRST_HOUR)] = '1';
        }
        return new String(cells);
    }

    private void task(Long projectId, String title, Long assigneeId, LocalDate dueDate, Long createdBy, TaskStatus status) {
        TeamTask task = new TeamTask(projectId, title, assigneeId, dueDate, createdBy);
        task.changeStatus(status);
        taskRepository.save(task);
    }

    private Skill skill(String name) {
        return skillRepository.findAll().stream()
                .filter(s -> s.getName().equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("기술 시드에 없는 기술입니다: " + name));
    }
}
