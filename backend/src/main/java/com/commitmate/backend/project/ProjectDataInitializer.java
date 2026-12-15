package com.commitmate.backend.project;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.commitmate.backend.common.ProjectField.*;
import static com.commitmate.backend.matching.TimeSlot.*;
import static com.commitmate.backend.skill.SkillCategory.*;

/**
 * 시연·검색 테스트용 프로젝트 시드 10개 (B-5).
 *
 * <ul>
 *   <li>분야·요구 기술이 서로 다른 프로젝트 10개. 그중 5개는 팀원이 이미 있고, 1개는 정원이 다 차서 모집 마감(CLOSED).</li>
 *   <li>1번은 계산 규칙 예시표와 같은 팀: 팀장(Java 3, Spring Boot 3), 요구 Java·Spring Boot·React 필수 r2, Docker 우대 r2
 *       → 팀 커버리지 60 (docs/matching/scoring-rules.md 3장).</li>
 *   <li>팀장·팀원 계정은 여기서 직접 만든다(사용자 시드 A-5가 아직 없어서). 이메일 leader01~10, member01~07 @seed.commitmate.dev,
 *       비밀번호는 모두 {@code seed.password} 설정값(로컬 기본값 seed1234!, 배포 서버는 환경 변수 SEED_PASSWORD).
 *       A-5에서 같은 이메일을 쓰면 겹치지 않는다.</li>
 *   <li>날짜는 "오늘" 기준으로 계산한다 → 언제 서버를 띄워도 마감일이 지나 있지 않다.</li>
 *   <li>leader01 계정이 이미 있으면 아무것도 하지 않는다 → 서버를 다시 켜도 두 번 들어가지 않는다.
 *       전체가 한 트랜잭션이라 중간에 실패하면 아무것도 남지 않는다.</li>
 *   <li>기술 이름으로 기술을 찾으므로 기술 시드({@code SkillDataInitializer}, Order 1)가 먼저 돌아야 한다.</li>
 *   <li>팀장·팀원 17명은 프로필이 완성된 상태로 넣는다(B-14). 주당 시간·시간대·관심 분야는 자기 프로젝트와 같게,
 *       희망 역할은 팀에서 맡은 역할로 채운다 → 로그인하면 프로필 편집이 아니라 홈으로 간다.</li>
 * </ul>
 */
@Component
@Order(2)
@RequiredArgsConstructor
public class ProjectDataInitializer implements ApplicationRunner {

    static final String EMAIL_DOMAIN = "@seed.commitmate.dev";

    private final ProjectRepository projectRepository;
    private final SkillRepository skillRepository;
    private final UserRepository userRepository;
    private final TeamService teamService;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    /**
     * 시드 계정 공통 비밀번호 (시연용, 진짜 사용자 계정 아님).
     * 저장소가 공개라서 배포 서버는 환경 변수 SEED_PASSWORD로 덮어쓴다(스프링이 seed.password로 자동 연결). 로컬은 기본값 그대로.
     * final이 아닌 이유: final이면 @RequiredArgsConstructor가 생성자 매개변수로 넣어서 @Value가 안 붙는다.
     */
    @Value("${seed.password:seed1234!}")
    private String seedPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.existsByEmail("leader01" + EMAIL_DOMAIN)) {
            return;
        }
        if (seedPassword.isBlank()) { // .env에 값이 없으면 compose가 ""를 넘긴다 → 기본값이 아니라 빈 비밀번호가 됨 (#99 리뷰)
            throw new IllegalStateException("seed.password(SEED_PASSWORD)가 비어 있습니다. 서버 .env를 확인하세요");
        }
        new Seed().all();
    }

    /** 시드 한 번에 쓰는 값(기술 목록, 오늘 날짜)을 묶어 두는 작업 단위 */
    private class Seed {

        private final Map<String, Skill> skills = skillRepository.findAll().stream()
                .collect(Collectors.toMap(Skill::getName, Function.identity()));
        private final LocalDate today = LocalDate.now(clock);
        private final String encodedPassword = passwordEncoder.encode(seedPassword); // BCrypt는 느려서 한 번만

        void all() {
            // 1. 계산 규칙 예시표와 같은 팀 (팀장 Java 3·Spring Boot 3 → 커버리지 60). 팀원 없음
            User leader1 = user("leader01", "김도윤", "Java:3, Spring Boot:3");
            Project p1 = project(leader1, "팀 프로젝트 팀원 매칭 웹 서비스",
                    "수업 팀플에서 역할에 맞는 팀원을 찾는 웹 서비스를 만듭니다. Spring Boot로 API를, React로 화면을 만들어요.",
                    Set.of(WEB), 7, 8, 10, Set.of(WEEKEND));
            p1.addRole(BACKEND, 2);
            p1.addRole(FRONTEND, 1);
            require(p1, "Java", 2);
            require(p1, "Spring Boot", 2);
            require(p1, "React", 2);
            prefer(p1, "Docker", 2);
            open(p1, leader1, BACKEND);

            // 2. 모바일 + 웹. 백엔드 자리는 이미 참
            User leader2 = user("leader02", "이서준", "Flutter:3, Figma:2");
            Project p2 = project(leader2, "캠퍼스 중고거래 앱",
                    "같은 학교 학생끼리 전공책·자취 용품을 사고파는 앱입니다. Flutter 앱과 Node.js 서버로 만들어요.",
                    Set.of(MOBILE, WEB), 10, 10, 8, Set.of(WEEKDAY_EVENING, WEEKEND));
            p2.addRole(FRONTEND, 2);
            p2.addRole(BACKEND, 1);
            p2.addRole(UI_UX, 1);
            require(p2, "Flutter", 2);
            require(p2, "Node.js", 2);
            prefer(p2, "MongoDB", 1);
            prefer(p2, "Figma", 2);
            open(p2, leader2, FRONTEND);
            join(p2, user("member01", "박지호", "Node.js:3, MongoDB:2, Express:2"), BACKEND);

            // 3. AI 챗봇. 요구 레벨 3짜리 기술 포함
            User leader3 = user("leader03", "최하은", "Python:4, PyTorch:3, LangChain:2");
            Project p3 = project(leader3, "강의 리뷰 요약 AI 챗봇",
                    "강의평을 모아 요약해 주고 질문에 답하는 챗봇입니다. LangChain과 FastAPI를 씁니다.",
                    Set.of(AI, WEB), 5, 6, 12, Set.of(WEEKDAY_EVENING));
            p3.addRole(AI_DATA, 2);
            p3.addRole(BACKEND, 1);
            p3.addRole(FRONTEND, 1);
            require(p3, "Python", 3);
            require(p3, "LangChain", 2);
            require(p3, "FastAPI", 2);
            prefer(p3, "React", 2);
            open(p3, leader3, AI_DATA);
            join(p3, user("member02", "정우진", "Python:3, Pandas:3, scikit-learn:2"), AI_DATA);

            // 4. 데이터 시각화. 소규모(2명), 팀원 없음
            User leader4 = user("leader04", "윤채원", "Python:3, Pandas:3");
            Project p4 = project(leader4, "서울 공공자전거 이용 데이터 대시보드",
                    "공공데이터로 대여소별 이용 패턴을 분석하고 대시보드로 보여줍니다.",
                    Set.of(DATA), 14, 5, 6, Set.of(WEEKEND));
            p4.addRole(AI_DATA, 1);
            p4.addRole(FRONTEND, 1);
            require(p4, "Python", 2);
            require(p4, "Pandas", 2);
            prefer(p4, "React", 1);
            prefer(p4, "TypeScript", 1);
            open(p4, leader4, AI_DATA);

            // 5. 게임
            User leader5 = user("leader05", "한지민", "JavaScript:3, TypeScript:2");
            Project p5 = project(leader5, "웹 브라우저 2D 로그라이크 게임",
                    "브라우저에서 바로 하는 짧은 로그라이크 게임을 만듭니다. 기획·아트 같이 하실 분도 환영해요.",
                    Set.of(GAME, WEB), 12, 8, 10, Set.of(WEEKEND));
            p5.addRole(FRONTEND, 2);
            p5.addRole(UI_UX, 1);
            require(p5, "JavaScript", 2);
            require(p5, "Figma", 2);
            prefer(p5, "TypeScript", 2);
            open(p5, leader5, FRONTEND);

            // 6. 인프라. 데브옵스 위주
            User leader6 = user("leader06", "오태양", "Docker:3, Kubernetes:2, AWS:2, Linux:3");
            Project p6 = project(leader6, "쿠버네티스 배포 자동화 실습",
                    "작은 Go 서비스를 AWS 위 쿠버네티스에 올리고 GitHub Actions로 배포를 자동화합니다.",
                    Set.of(INFRA), 9, 6, 8, Set.of(WEEKDAY_DAY, WEEKDAY_EVENING));
            p6.addRole(DEVOPS, 2);
            p6.addRole(BACKEND, 1);
            require(p6, "Docker", 3);
            require(p6, "Kubernetes", 2);
            require(p6, "AWS", 2);
            prefer(p6, "GitHub Actions", 2);
            prefer(p6, "Go", 2);
            open(p6, leader6, DEVOPS);
            join(p6, user("member03", "서민재", "Go:3, Docker:2, PostgreSQL:2"), BACKEND);

            // 7. IoT
            User leader7 = user("leader07", "임수아", "Python:3, Linux:2");
            Project p7 = project(leader7, "스마트 화분 물주기 알림",
                    "센서로 흙 습도를 재서 앱으로 물 줄 때를 알려줍니다. 라즈베리파이와 React Native를 씁니다.",
                    Set.of(IOT, MOBILE), 20, 8, 6, Set.of(WEEKEND));
            p7.addRole(BACKEND, 1);
            p7.addRole(FRONTEND, 1);
            require(p7, "Python", 2);
            require(p7, "React Native", 2);
            prefer(p7, "Linux", 2);
            prefer(p7, "MySQL", 1);
            open(p7, leader7, BACKEND);

            // 8. 기획자가 팀장. 팀원 2명
            User leader8 = user("leader08", "강예린", "요구사항 정의:3, Notion:3, Jira:2, 화면 설계서:2");
            Project p8 = project(leader8, "동아리 일정·회비 관리 웹",
                    "동아리 운영진이 일정과 회비를 한 곳에서 관리하는 웹 서비스입니다.",
                    Set.of(WEB), 6, 8, 10, Set.of(WEEKDAY_EVENING, WEEKEND));
            p8.addRole(PLANNING, 1);
            p8.addRole(FRONTEND, 2);
            p8.addRole(BACKEND, 2);
            require(p8, "TypeScript", 2);
            require(p8, "Next.js", 2);
            require(p8, "NestJS", 2);
            prefer(p8, "PostgreSQL", 2);
            prefer(p8, "Tailwind CSS", 1);
            open(p8, leader8, PLANNING);
            join(p8, user("member04", "조현우", "TypeScript:3, Next.js:2, Tailwind CSS:3"), FRONTEND);
            join(p8, user("member05", "배소율", "NestJS:2, TypeScript:2, PostgreSQL:3"), BACKEND);

            // 9. 디자인 위주
            User leader9 = user("leader09", "신유나", "Figma:4, 프로토타이핑:3, 사용성 테스트:3");
            Project p9 = project(leader9, "학교 앱 UX 리서치·리디자인",
                    "불편한 학교 앱을 사용성 테스트로 분석하고 새로 디자인합니다. iOS 프로토타입까지 만들어 봐요.",
                    Set.of(MOBILE), 8, 5, 5, Set.of(WEEKDAY_DAY));
            p9.addRole(UI_UX, 2);
            p9.addRole(FRONTEND, 1);
            require(p9, "Figma", 3);
            require(p9, "사용성 테스트", 2);
            prefer(p9, "프로토타이핑", 2);
            prefer(p9, "Swift", 2);
            open(p9, leader9, UI_UX);

            // 10. 정원이 모두 차서 모집 마감(CLOSED)
            User leader10 = user("leader10", "문건우", "Kotlin:3, Spring Boot:3, MySQL:2");
            Project p10 = project(leader10, "Kotlin 스프링 맛집 추천 API",
                    "학교 주변 맛집 리뷰를 모아 취향에 맞게 추천하는 API 서버와 간단한 웹을 만듭니다.",
                    Set.of(WEB, DATA), 4, 6, 8, Set.of(WEEKDAY_EVENING));
            p10.addRole(BACKEND, 2);
            p10.addRole(FRONTEND, 1);
            require(p10, "Kotlin", 2);
            require(p10, "Spring Boot", 2);
            require(p10, "MySQL", 2);
            prefer(p10, "Redis", 1);
            open(p10, leader10, BACKEND);
            join(p10, user("member06", "홍지안", "Kotlin:2, Spring Boot:2, Redis:2"), BACKEND);
            join(p10, user("member07", "장하린", "React:3, JavaScript:3, HTML/CSS:3"), FRONTEND);
        }

        /** 시드 사용자. skillLevels 예: "Java:3, Spring Boot:3" */
        private User user(String id, String name, String skillLevels) {
            User user = new User(id + EMAIL_DOMAIN, encodedPassword, name);
            for (String token : skillLevels.split(",")) {
                String[] nameAndLevel = token.strip().split(":");
                user.addSkill(skill(nameAndLevel[0]), Integer.parseInt(nameAndLevel[1]));
            }
            return userRepository.save(user); // id가 있어야 팀장·팀원으로 쓸 수 있음
        }

        /** 마감일 = 오늘 + deadlineInDays, 시작일 = 마감 3일 뒤, 종료일 = 시작 + weeks주 */
        private Project project(User leader, String title, String description, Set<ProjectField> fields,
                                int deadlineInDays, int weeks, int weeklyHours, Set<TimeSlot> timeSlots) {
            LocalDate deadline = today.plusDays(deadlineInDays);
            LocalDate startDate = deadline.plusDays(3);
            return Project.builder()
                    .leaderId(leader.getId())
                    .title(title)
                    .description(description)
                    .fields(fields)
                    .deadline(deadline)
                    .startDate(startDate)
                    .endDate(startDate.plusWeeks(weeks))
                    .weeklyHours(weeklyHours)
                    .timeSlots(timeSlots)
                    .build();
        }

        private void require(Project project, String skillName, int level) {
            project.addSkill(skill(skillName), true, level);
        }

        private void prefer(Project project, String skillName, int level) {
            project.addSkill(skill(skillName), false, level);
        }

        /** 프로젝트 등록(ProjectService.create)과 같은 순서: 필수 기술 검사 → 팀장 자리 채움 → 저장 → 팀 생성 */
        private void open(Project project, User leader, SkillCategory leaderRole) {
            project.validateHasMandatorySkill();
            project.assignLeaderRole(leaderRole);
            completeProfile(leader, project, leaderRole);
            projectRepository.save(project);
            teamService.createTeam(project, leader.getId(), leaderRole);
        }

        /** 지원 승인(ApplicationService.approve)과 같은 순서: 자리 채움 → 팀원 추가 → 다 찼으면 마감 */
        private void join(Project project, User member, SkillCategory role) {
            project.findRole(role).orElseThrow().increaseFilled();
            completeProfile(member, project, role);
            teamService.addMember(project.getId(), member.getId(), role, LocalDateTime.now(clock));
            if (project.isAllRolesFull()) {
                project.close();
            }
        }

        /**
         * 프로필 완성(isProfileComplete): 주당 시간·시간대·관심 분야는 프로젝트와 같게, 희망 역할은 팀에서 맡은 역할.
         * 학과·학년·소개·GitHub는 선택이라 비운다. user()에서 이미 저장한 엔티티라 변경 감지로 반영된다.
         */
        private void completeProfile(User user, Project project, SkillCategory role) {
            user.updateProfile(null, null, null, null, role,
                    project.getWeeklyHours(), project.getTimeSlots(), project.getFields());
        }

        private Skill skill(String name) {
            Skill skill = skills.get(name);
            if (skill == null) {
                throw new IllegalStateException("기술 시드에 없는 기술입니다: " + name);
            }
            return skill;
        }
    }
}
