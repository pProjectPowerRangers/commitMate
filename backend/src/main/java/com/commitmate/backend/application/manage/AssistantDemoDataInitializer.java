package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.ApplicationService;
import com.commitmate.backend.application.dto.ApplicationCreateRequest;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillRepository;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.User;
import com.commitmate.backend.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.commitmate.backend.skill.SkillCategory.AI_DATA;
import static com.commitmate.backend.skill.SkillCategory.BACKEND;
import static com.commitmate.backend.skill.SkillCategory.FRONTEND;

/**
 * 팀장 AI 도우미 시연용 공고 1개 + 지원자 6명. 도우미가 켜져 있을 때만 넣는다.
 * "혼자 1·2등인 두 명을 뽑는 것보다 더 좋은 조합이 있다"를 보여 준다.
 *
 * <p>팀장은 도우주 demo-a(React 3·Java 1). 요구 기술은 React·Java·Spring Boot·Python 필수 r2, LangChain·Redis 우대 r2.
 * <pre>
 * 지금 팀 커버리지 32
 * 지원자           역할        혼자 합류   가능 시간
 * 이준호 user02    백엔드      71          평일 저녁·주말   ← 혼자 1등 (Java·Spring Boot·Redis)
 * 김민서 user01    백엔드      64          주말            ← 혼자 2등인데 이준호와 기술이 겹침
 * 서예진 user22    AI·데이터   61          평일 저녁       ← Python·LangChain
 * 노현수 user23    AI·데이터   54          주말            ← Python
 * 박서윤 user03    백엔드      54          주말
 * 김태윤 user10    프론트엔드  32          주말            ← 팀장과 React가 겹쳐 그대로
 *
 * 2명을 뽑는다면
 *   이준호 + 김민서 =  71   (혼자 1등 + 2등. 이준호 혼자일 때와 같다)
 *   이준호 + 서예진 = 100   ← 가장 좋은 조합
 * 주말에 되는 사람 중 2명
 *   이준호 + 노현수 =  93   (서예진은 주말에 안 돼서 답이 바뀐다)
 * </pre>
 * 새 계정은 만들지 않고 사용자 시드의 계정을 쓴다. 같은 제목의 공고가 이미 있으면 다시 만들지 않는다.
 */
@Slf4j
@Component
@Order(6)   // 기술(1) → 프로젝트(2) → 사용자(3) → 협업 온도(4) → 협업 공간(5) 시드 다음
@ConditionalOnProperty(name = "commitmate.ai.assistant.enabled", havingValue = "true")
@RequiredArgsConstructor
public class AssistantDemoDataInitializer implements ApplicationRunner {

    static final String TITLE = "강의평 요약 AI 서비스";
    private static final String EMAIL_DOMAIN = "@seed.commitmate.dev";
    private static final String LEADER = "demo-a";

    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final SkillRepository skillRepository;
    private final TeamService teamService;
    private final ApplicationService applicationService;
    private final Clock clock;

    private record Entry(SkillCategory role, String motivation) {}

    /** 지원한 순서대로. 지원 동기는 AI에게 보내지 않는다 (assistant 패키지의 TeamTools) */
    private static final Map<String, Entry> APPLICANTS = new LinkedHashMap<>();
    static {
        APPLICANTS.put("user01", new Entry(BACKEND, "JPA로 게시판 API를 만들어 봤어요. 강의평 등록과 조회 API를 맡고 싶어요."));
        APPLICANTS.put("user10", new Entry(FRONTEND, "React로 화면을 여러 번 만들었어요. 강의평 목록 화면을 맡고 싶어요."));
        APPLICANTS.put("user23", new Entry(AI_DATA, "Python으로 데이터를 정리하고 분석해 봤어요. 강의평 분류를 해 보고 싶어요."));
        APPLICANTS.put("user02", new Entry(BACKEND, "Spring Boot와 Redis로 서비스를 만들어 봤어요. 서버 전체를 맡을 수 있어요."));
        APPLICANTS.put("user03", new Entry(BACKEND, "Spring은 아직 배우는 중이지만 주말마다 꾸준히 참여할 수 있어요."));
        APPLICANTS.put("user22", new Entry(AI_DATA, "LangChain으로 요약 기능을 만들어 봤어요. 강의평 요약을 맡고 싶어요."));
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Optional<User> leader = find(LEADER);
        if (leader.isEmpty() || APPLICANTS.keySet().stream().anyMatch(id -> find(id).isEmpty())) {
            log.info("AI 도우미 시연 데이터를 건너뜁니다: 시드 계정이 없습니다");
            return;
        }
        Long leaderId = leader.get().getId();
        boolean exists = projectRepository.findByLeaderIdOrderByCreatedAtDescIdDesc(leaderId).stream()
                .anyMatch(p -> p.getTitle().equals(TITLE));
        if (exists) return;

        Long projectId = createProject(leaderId);
        // 지원하기 API와 같은 길로 넣는다 (중복·정원·마감 검사가 똑같이 돈다)
        APPLICANTS.forEach((id, entry) -> applicationService.apply(find(id).orElseThrow().getId(), projectId,
                new ApplicationCreateRequest(entry.role(), entry.motivation())));
        log.info("AI 도우미 시연 데이터를 넣었습니다: 프로젝트 {}", projectId);
    }

    private Long createProject(Long leaderId) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        Project project = Project.builder()
                .leaderId(leaderId)
                .title(TITLE)
                .description("흩어진 강의평을 모아 AI가 장점과 단점을 짧게 요약해 주는 웹 서비스입니다. "
                        + "화면은 우주가 맡고 있어요. 서버와 AI 요약을 함께 만들 팀원을 찾아요.")
                .fields(Set.of(ProjectField.WEB, ProjectField.AI))
                .deadline(today.plusDays(14))
                .startDate(today.plusDays(16))
                .endDate(today.plusDays(70))
                .weeklyHours(10)
                .timeSlots(Set.of(TimeSlot.WEEKDAY_EVENING, TimeSlot.WEEKEND))
                .build();
        project.addRole(FRONTEND, 2);
        project.addRole(BACKEND, 2);
        project.addRole(AI_DATA, 1);
        project.addSkill(skill("React"), true, 2);
        project.addSkill(skill("Java"), true, 2);
        project.addSkill(skill("Spring Boot"), true, 2);
        project.addSkill(skill("Python"), true, 2);
        project.addSkill(skill("LangChain"), false, 2);
        project.addSkill(skill("Redis"), false, 2);

        // 프로젝트 등록 API와 같은 순서. 합류일은 협업 공간 시드의 팀들보다 앞이라 도우주의 협업 공간 목록에서 아래에 놓인다
        project.validateHasMandatorySkill();
        project.assignLeaderRole(FRONTEND);
        projectRepository.save(project);
        teamService.createTeam(project, leaderId, FRONTEND, now.minusDays(26));
        return project.getId();
    }

    private Optional<User> find(String id) {
        return userRepository.findByEmail(id + EMAIL_DOMAIN);
    }

    private Skill skill(String name) {
        return skillRepository.findAll().stream()
                .filter(s -> s.getName().equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("기술 시드에 없는 기술입니다: " + name));
    }
}
