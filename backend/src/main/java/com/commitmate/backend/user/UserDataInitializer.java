package com.commitmate.backend.user;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static com.commitmate.backend.common.ProjectField.*;
import static com.commitmate.backend.matching.TimeSlot.*;
import static com.commitmate.backend.skill.SkillCategory.*;

/**
 * 사용자 시드 (A-5). 시연용 계정 4개 + 지원자 30명을 프로필까지 다 채워서 넣는다.
 * demo-leader 계정이 이미 있으면 아무것도 하지 않는다 → 서버를 다시 켜도 두 번 들어가지 않는다.
 * 전체가 한 트랜잭션이라 중간에 실패하면 아무것도 남지 않는다.
 */
@Component
@Order(3) // 기술 시드(Order 1)가 먼저 돌아야 기술을 이름으로 찾을 수 있다
public class UserDataInitializer implements ApplicationRunner {

    static final String EMAIL_DOMAIN = "@seed.commitmate.dev"; // #84와 같은 도메인. 앞부분(demo-, user)으로 구분

    private final UserRepository userRepository;
    private final SkillRepository skillRepository;
    private final PasswordEncoder passwordEncoder;
    private final String seedPassword;

    // 시드가 한 번 도는 동안만 쓰는 값 (run 처음에 채움)
    private Map<String, Skill> skillsByName;
    private String encodedPassword;

    public UserDataInitializer(UserRepository userRepository,
                               SkillRepository skillRepository,
                               PasswordEncoder passwordEncoder,
                               @Value("${seed.password:seed1234!}") String seedPassword) { // 배포 서버는 환경 변수 SEED_PASSWORD
        this.userRepository = userRepository;
        this.skillRepository = skillRepository;
        this.passwordEncoder = passwordEncoder;
        this.seedPassword = seedPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.existsByEmail("demo-leader" + EMAIL_DOMAIN)) {
            return;
        }
        if (seedPassword.isBlank()) { // .env에 값이 없으면 compose가 ""를 넘긴다 → 기본값이 아니라 빈 비밀번호가 됨
            throw new IllegalStateException("seed.password(SEED_PASSWORD)가 비어 있습니다. 서버 .env를 확인하세요");
        }

        skillsByName = new HashMap<>();
        for (Skill skill : skillRepository.findAll()) {
            skillsByName.put(skill.getName(), skill);
        }
        encodedPassword = passwordEncoder.encode(seedPassword); // BCrypt는 느려서 한 번만 하고 모두 같이 쓴다

        demoAccounts();
        applicants();
    }

    /**
     * 시연용 계정 4개 (docs/demo-checklist.md). 기술은 계산 규칙 예시표(scoring-rules.md 3장)와 같다.
     * 시연 프로젝트(Java·Spring Boot·React 필수 r2, Docker 우대 r2, WEB, 주 10시간, 주말) 기준
     * 팀장 커버리지 60 / A 매칭 47·기여도 100 / B 매칭 79·기여도 13 / C 매칭 40·기여도 38
     */
    private void demoAccounts() {
        save("demo-leader", "주현서", "컴퓨터공학과", 4, BACKEND, 10, Set.of(WEEKEND), Set.of(WEB),
                "Java:3, Spring Boot:3");
        save("demo-a", "도우주", "소프트웨어학과", 3, FRONTEND, 6, Set.of(WEEKEND), Set.of(GAME), // 분야를 일부러 다르게 → 매칭은 낮고 기여도는 높음
                "React:3, Java:1, Docker:2");
        save("demo-b", "황태준", "컴퓨터공학과", 3, BACKEND, 10, Set.of(WEEKEND), Set.of(WEB),
                "Java:4, Spring Boot:4, Docker:1");
        save("demo-c", "김서연", "정보통신공학과", 2, FRONTEND, 8, Set.of(WEEKDAY_EVENING), Set.of(WEB),
                "React:1");
    }

    /**
     * 지원자 30명. 역할별 BACKEND 9, FRONTEND 9, DEVOPS 3, AI_DATA 4, UI_UX 3, PLANNING 2.
     * 프로젝트 시드 10개마다 잘 맞는 사람과 덜 맞는 사람이 섞이게 골랐다.
     * 예: 1번 공고(팀장 Java 3·Spring Boot 3)에서 user01은 매칭 76·기여도 0, user10은 매칭 58·기여도 75
     */
    private void applicants() {
        // BACKEND 9
        save("user01", "김민서", "컴퓨터공학과", 3, BACKEND, 12, Set.of(WEEKEND), Set.of(WEB),
                "Java:3, Spring Boot:3, Spring Data JPA:2, MySQL:2"); // 1번 팀과 기술이 겹침 → 매칭↑ 기여도↓
        save("user02", "이준호", "소프트웨어학과", 4, BACKEND, 15, Set.of(WEEKDAY_EVENING, WEEKEND), Set.of(WEB, INFRA),
                "Java:4, Spring Boot:3, Docker:2, Redis:2");
        save("user03", "박서윤", "컴퓨터공학과", 2, BACKEND, 8, Set.of(WEEKEND), Set.of(WEB),
                "Java:2, Spring Boot:1, MySQL:1");
        save("user04", "정하준", "정보통신공학과", 3, BACKEND, 10, Set.of(WEEKDAY_EVENING), Set.of(WEB, MOBILE),
                "Node.js:3, Express:3, MongoDB:3");
        save("user05", "최유진", "컴퓨터공학과", 4, BACKEND, 12, Set.of(WEEKDAY_EVENING, WEEKEND), Set.of(WEB),
                "NestJS:3, TypeScript:3, PostgreSQL:2");
        save("user06", "장민재", "소프트웨어학과", 3, BACKEND, 10, Set.of(WEEKDAY_EVENING), Set.of(AI, WEB),
                "FastAPI:3, Python:3, PostgreSQL:2");
        save("user07", "한소희", "컴퓨터공학과", 2, BACKEND, 6, Set.of(WEEKEND), Set.of(WEB, DATA),
                "Kotlin:2, Spring Boot:2, MySQL:2");
        save("user08", "송재원", "컴퓨터공학과", 4, BACKEND, 20, Set.of(WEEKDAY_DAY, WEEKDAY_EVENING), Set.of(INFRA),
                "Go:3, PostgreSQL:3, Docker:2");
        save("user09", "류지아", "산업공학과", 1, BACKEND, 4, Set.of(WEEKEND), Set.of(WEB),
                "Django:1, Python:2"); // 새내기: 레벨·시간이 낮은 경우

        // FRONTEND 9
        save("user10", "김태윤", "컴퓨터공학과", 3, FRONTEND, 10, Set.of(WEEKEND), Set.of(WEB),
                "React:3, TypeScript:3, JavaScript:3, HTML/CSS:3"); // 1번 팀에 없는 React → 기여도↑
        save("user11", "이나은", "소프트웨어학과", 2, FRONTEND, 8, Set.of(WEEKDAY_EVENING), Set.of(WEB, GAME),
                "JavaScript:3, TypeScript:2, HTML/CSS:3");
        save("user12", "박건우", "컴퓨터공학과", 4, FRONTEND, 15, Set.of(WEEKDAY_EVENING, WEEKEND), Set.of(MOBILE),
                "Flutter:3, JavaScript:2");
        save("user13", "정예은", "정보통신공학과", 3, FRONTEND, 10, Set.of(WEEKEND), Set.of(MOBILE, IOT),
                "React Native:3, JavaScript:3, TypeScript:2");
        save("user14", "강시우", "소프트웨어학과", 3, FRONTEND, 12, Set.of(WEEKDAY_EVENING, WEEKEND), Set.of(WEB),
                "Next.js:3, TypeScript:3, Tailwind CSS:2, React:3");
        save("user15", "조은서", "컴퓨터공학과", 2, FRONTEND, 5, Set.of(WEEKDAY_EVENING), Set.of(WEB),
                "React:2, JavaScript:2");
        save("user16", "윤도하", "미디어학과", 1, FRONTEND, 6, Set.of(WEEKEND), Set.of(GAME),
                "HTML/CSS:2, JavaScript:1");
        save("user17", "임하윤", "컴퓨터공학과", 4, FRONTEND, 10, Set.of(WEEKDAY_DAY), Set.of(MOBILE),
                "Swift:3, Figma:2");
        save("user18", "오지훈", "소프트웨어학과", 3, FRONTEND, 8, Set.of(WEEKDAY_EVENING, WEEKEND), Set.of(WEB, DATA),
                "Vue.js:3, JavaScript:3, TypeScript:1"); // Vue.js를 원하는 공고가 없음 → 어디서든 매칭이 낮은 경우

        // DEVOPS 3
        save("user19", "신동현", "컴퓨터공학과", 4, DEVOPS, 15, Set.of(WEEKDAY_DAY, WEEKDAY_EVENING), Set.of(INFRA),
                "Docker:3, Kubernetes:3, AWS:3, GitHub Actions:2");
        save("user20", "권나연", "정보통신공학과", 3, DEVOPS, 8, Set.of(WEEKDAY_EVENING), Set.of(INFRA, WEB),
                "Docker:2, AWS:2, Linux:3, Nginx:2");
        save("user21", "백승민", "컴퓨터공학과", 2, DEVOPS, 6, Set.of(WEEKEND), Set.of(INFRA, IOT),
                "Linux:2, Docker:1, GitHub Actions:1");

        // AI_DATA 4
        save("user22", "서예진", "통계학과", 4, AI_DATA, 12, Set.of(WEEKDAY_EVENING), Set.of(AI),
                "Python:4, PyTorch:3, LangChain:3");
        save("user23", "노현수", "데이터사이언스학과", 3, AI_DATA, 10, Set.of(WEEKEND), Set.of(DATA, AI),
                "Python:3, Pandas:3, scikit-learn:3");
        save("user24", "유다인", "통계학과", 2, AI_DATA, 6, Set.of(WEEKEND), Set.of(DATA),
                "Python:2, Pandas:2");
        save("user25", "진우성", "컴퓨터공학과", 3, AI_DATA, 8, Set.of(WEEKDAY_EVENING), Set.of(AI, IOT),
                "Python:3, TensorFlow:2, Linux:2");

        // UI_UX 3 · PLANNING 2: 전문 디자이너·기획자가 아니라 그 역할을 겸하는 개발자 (상세 설계 1장, #99 태준 리뷰)
        save("user26", "고은채", "컴퓨터공학과", 3, UI_UX, 10, Set.of(WEEKDAY_DAY), Set.of(MOBILE),
                "React:2, Figma:3, 사용성 테스트:3, 프로토타이핑:2");
        save("user27", "남윤아", "소프트웨어학과", 2, UI_UX, 8, Set.of(WEEKEND), Set.of(GAME, WEB),
                "JavaScript:2, Figma:3, 와이어프레임:2");
        save("user28", "양하람", "컴퓨터공학과", 4, UI_UX, 6, Set.of(WEEKDAY_EVENING), Set.of(MOBILE, WEB),
                "Swift:2, Figma:2, 프로토타이핑:3, 와이어프레임:3");

        save("user29", "전수빈", "소프트웨어학과", 3, PLANNING, 10, Set.of(WEEKDAY_EVENING, WEEKEND), Set.of(WEB),
                "Java:2, Spring Boot:2, 요구사항 정의:3, 화면 설계서:2, Notion:3");
        save("user30", "심재현", "정보통신공학과", 2, PLANNING, 5, Set.of(WEEKEND), Set.of(WEB, MOBILE),
                "TypeScript:2, React:1, Jira:2, Notion:2");
    }

    /**
     * 시드 사용자 1명을 프로필까지 채워 저장한다. skillLevels 예: "Java:3, Spring Boot:3"
     */
    private void save(String id, String name, String major, int grade, SkillCategory preferredRole,
                      int weeklyHours, Set<TimeSlot> timeSlots, Set<ProjectField> interests, String skillLevels) {
        User user = new User(id + EMAIL_DOMAIN, encodedPassword, name);
        user.updateProfile(major, grade, null, null, preferredRole, weeklyHours, timeSlots, interests); // 소개·GitHub는 선택이라 비움
        for (String token : skillLevels.split(",")) {
            String[] nameAndLevel = token.strip().split(":");
            user.addSkill(skill(nameAndLevel[0]), Integer.parseInt(nameAndLevel[1])); // 레벨 1~4 밖이면 UserSkill이 예외
        }
        userRepository.save(user); // cascade라 UserSkill도 같이 저장된다
    }

    private Skill skill(String name) {
        Skill skill = skillsByName.get(name);
        if (skill == null) { // 오타로 이름이 틀리면 조용히 빠지지 않고 서버 시작이 실패한다
            throw new IllegalStateException("기술 시드에 없는 기술입니다: " + name);
        }
        return skill;
    }
}