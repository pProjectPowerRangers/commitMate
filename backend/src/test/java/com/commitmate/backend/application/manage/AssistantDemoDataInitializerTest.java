package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.ApplicationRepository;
import com.commitmate.backend.application.ApplicationService;
import com.commitmate.backend.application.ApprovalLocker;
import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.global.config.PasswordConfig;
import com.commitmate.backend.global.config.TimeConfig;
import com.commitmate.backend.matching.MatchingConfig;
import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRepository;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.skill.SkillDataInitializer;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.team.TeamService;
import com.commitmate.backend.user.UserDataInitializer;
import com.commitmate.backend.user.UserRepository;
import com.commitmate.backend.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** 시연 데이터가 "혼자 1·2등보다 좋은 조합이 있다"를 실제 계산으로 보여 주는지. 컨텍스트가 뜰 때 시드가 이미 한 번 돈다 */
@DataJpaTest(properties = "commitmate.ai.assistant.enabled=true")
@Import({JpaAuditingConfig.class, TimeConfig.class, PasswordConfig.class, MatchingConfig.class, MatchingService.class,
        SkillDataInitializer.class, UserDataInitializer.class, AssistantDemoDataInitializer.class,
        ApplicationService.class, ApprovalLocker.class, ProjectService.class, TeamService.class, UserService.class,
        SkillService.class, ProjectSnapshotLoader.class, BalanceService.class, TeamBoardService.class, CombinationFinder.class})
@DisplayName("AI 도우미 시연 데이터")
class AssistantDemoDataInitializerTest {

    @Autowired UserRepository userRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ApplicationRepository applicationRepository;
    @Autowired TeamBoardService teamBoardService;
    @Autowired CombinationFinder finder;
    @Autowired AssistantDemoDataInitializer initializer;

    private Long leaderId;
    private TeamBoard board;

    @BeforeEach
    void setUp() {
        leaderId = userRepository.findByEmail("demo-a@seed.commitmate.dev").orElseThrow().getId();
        board = teamBoardService.load(leaderId, demoProjects().getFirst().getId());
    }

    private List<Project> demoProjects() {
        return projectRepository.findByLeaderIdOrderByCreatedAtDescIdDesc(leaderId).stream()
                .filter(p -> p.getTitle().equals(AssistantDemoDataInitializer.TITLE)).toList();
    }

    @Test
    @DisplayName("혼자 합류할 때 1등은 이준호 71, 2등은 김민서 64")
    void alone() {
        assertThat(board.balance().coverage().score()).isEqualTo(32);
        assertThat(board.candidates().stream().collect(Collectors.toMap(TeamBoard.Candidate::nickname, TeamBoard.Candidate::coverageAfter)))
                .containsOnly(Map.entry("이준호", 71), Map.entry("김민서", 64), Map.entry("서예진", 61),
                        Map.entry("노현수", 54), Map.entry("박서윤", 54), Map.entry("김태윤", 32));
        assertThat(board.candidates().stream().limit(2).map(TeamBoard.Candidate::nickname)).containsExactly("이준호", "김민서");
    }

    @Test
    @DisplayName("2명이면 1등 + 2등(71)이 아니라 이준호 + 서예진이 100으로 하나뿐인 1등")
    void bestPair() {
        CombinationFinder.Result best = finder.best(board, board.candidates(), List.of(), 2, 3);
        assertThat(names(best)).containsExactlyInAnyOrder("이준호", "서예진");
        assertThat(best.best().getFirst().coverageAfter()).isEqualTo(100);
        assertThat(best.tied()).isEqualTo(1);

        CombinationFinder.Result topTwo = finder.best(board, board.candidates().subList(0, 2), List.of(), 2, 1);
        assertThat(names(topTwo)).containsExactlyInAnyOrder("이준호", "김민서");
        assertThat(topTwo.best().getFirst().coverageAfter()).isEqualTo(71);
    }

    @Test
    @DisplayName("주말에 되는 사람만 보면 답이 이준호 + 노현수(93)로 바뀐다")
    void weekendPair() {
        List<TeamBoard.Candidate> weekend = board.candidates().stream()
                .filter(c -> c.timeSlots().contains(TimeSlot.WEEKEND)).toList();
        CombinationFinder.Result best = finder.best(board, weekend, List.of(), 2, 3);
        assertThat(names(best)).containsExactlyInAnyOrder("이준호", "노현수");
        assertThat(best.best().getFirst().coverageAfter()).isEqualTo(93);
        assertThat(best.tied()).isEqualTo(1);
    }

    @Test
    @DisplayName("서버를 다시 켜도 공고와 지원이 두 번 들어가지 않는다")
    void once() {
        long applications = applicationRepository.count();
        initializer.run(new DefaultApplicationArguments());
        assertThat(demoProjects()).hasSize(1);
        assertThat(applicationRepository.count()).isEqualTo(applications);
    }

    private static List<String> names(CombinationFinder.Result result) {
        return result.best().getFirst().members().stream().map(TeamBoard.Candidate::nickname).toList();
    }
}
