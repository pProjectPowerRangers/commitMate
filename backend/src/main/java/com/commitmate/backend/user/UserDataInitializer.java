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

        skillsByName = new HashMap<>();
        for (Skill skill : skillRepository.findAll()) {
            skillsByName.put(skill.getName(), skill);
        }
        encodedPassword = passwordEncoder.encode(seedPassword); // BCrypt는 느려서 한 번만 하고 모두 같이 쓴다

        demoAccounts();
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

    /** 시드 사용자 1명을 프로필까지 채워 저장한다. skillLevels 예: "Java:3, Spring Boot:3" */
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