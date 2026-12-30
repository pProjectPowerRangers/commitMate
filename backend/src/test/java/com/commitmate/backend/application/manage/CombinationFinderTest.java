package com.commitmate.backend.application.manage;

import com.commitmate.backend.matching.CoverageCalculator;
import com.commitmate.backend.matching.MatchingCalculator;
import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.SkillRequirement;
import com.commitmate.backend.skill.SkillCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.LongStream;

import static com.commitmate.backend.skill.SkillCategory.BACKEND;
import static com.commitmate.backend.skill.SkillCategory.FRONTEND;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 요구 기술 4개(전부 필수, 요구 레벨 2)를 아무도 못 하는 팀. 한 개를 채울 때마다 커버리지가 25씩 오른다. */
class CombinationFinderTest {

    private static final long JAVA = 1, SPRING = 2, REACT = 3, DOCKER = 4;

    private final CombinationFinder finder =
            new CombinationFinder(new MatchingService(new MatchingCalculator(), new CoverageCalculator()));

    private static TeamBoard.Candidate person(long id, SkillCategory role, int remaining, int matchScore, Long... skills) {
        Map<Long, Integer> levels = new HashMap<>();
        for (Long skill : skills) levels.put(skill, 2);
        return new TeamBoard.Candidate(id, "이름" + id, role, remaining, levels, matchScore, null, 0, 10, Set.of(), List.of(), List.of());
    }

    private static TeamBoard board(TeamBoard.Candidate... candidates) {
        return new TeamBoard(null, List.of(new SkillRequirement(JAVA, 2, true), new SkillRequirement(SPRING, 2, true),
                new SkillRequirement(REACT, 2, true), new SkillRequirement(DOCKER, 2, true)),
                List.of(Map.of()), List.of(), List.of(candidates));
    }

    @Test
    @DisplayName("혼자서 1·2등인 두 사람보다 서로 다른 기술을 채우는 조합이 위다")
    void complementary() {
        var first = person(1, BACKEND, 2, 90, JAVA, SPRING, REACT);     // 혼자 75
        var second = person(2, BACKEND, 2, 80, JAVA, SPRING, REACT);    // 혼자 75, 첫 번째와 겹침
        var docker = person(3, BACKEND, 2, 30, DOCKER);                 // 혼자 25
        TeamBoard board = board(first, second, docker);

        CombinationFinder.Result result = finder.best(board, board.candidates(), List.of(), 2, 3);

        assertThat(result.total()).isEqualTo(3);
        assertThat(result.best()).containsExactly(
                new CombinationFinder.Combination(List.of(first, docker), 100),    // 커버리지가 같으면 매칭 합이 높은 쪽
                new CombinationFinder.Combination(List.of(second, docker), 100),
                new CombinationFinder.Combination(List.of(first, second), 75));
    }

    @Test
    @DisplayName("1등과 커버리지가 같은 조합 수를 센다. 돌려주는 개수(limit)에 잘린 조합도 센다")
    void tied() {
        TeamBoard same = board(person(1, BACKEND, 4, 50, JAVA), person(2, BACKEND, 4, 40, JAVA),
                person(3, BACKEND, 4, 30, JAVA), person(4, BACKEND, 4, 20, JAVA));
        assertThat(finder.best(same, same.candidates(), List.of(), 2, 3).tied()).isEqualTo(6);
        assertThat(finder.best(same, same.candidates(), List.of(), 2, 3).best()).hasSize(3);

        TeamBoard one = board(person(1, BACKEND, 3, 50, JAVA), person(2, BACKEND, 3, 40, SPRING), person(3, BACKEND, 3, 30, JAVA));
        assertThat(finder.best(one, one.candidates(), List.of(), 2, 3).tied()).isEqualTo(2);     // 1+2, 2+3
        assertThat(finder.best(one, List.of(), List.of(), 2, 3).tied()).isZero();                // 조합이 없음
    }

    @Test
    @DisplayName("역할의 남은 자리보다 많이 뽑는 조합과 자리가 없는 지원자는 뺀다")
    void capacity() {
        var back1 = person(1, BACKEND, 1, 50, JAVA);
        var back2 = person(2, BACKEND, 1, 50, SPRING);
        var front = person(3, FRONTEND, 1, 50, REACT);
        var full = person(4, SkillCategory.DEVOPS, 0, 99, DOCKER);
        TeamBoard board = board(back1, back2, front, full);

        CombinationFinder.Result result = finder.best(board, board.candidates(), List.of(), 2, 10);

        assertThat(result.best()).extracting(CombinationFinder.Combination::members)
                .containsExactlyInAnyOrder(List.of(back1, front), List.of(back2, front));
        assertThat(finder.best(board, board.candidates(), List.of(), 3, 10).total()).isZero();
    }

    @Test
    @DisplayName("꼭 포함할 사람을 정하면 그 사람이 든 조합만 나온다")
    void include() {
        var a = person(1, BACKEND, 3, 50, JAVA);
        var b = person(2, BACKEND, 3, 50, SPRING);
        var c = person(3, BACKEND, 3, 50, REACT);
        TeamBoard board = board(a, b, c);

        assertThat(finder.best(board, board.candidates(), List.of(c), 2, 10).best())
                .extracting(CombinationFinder.Combination::members)
                .containsExactlyInAnyOrder(List.of(c, a), List.of(c, b));
    }

    @Test
    @DisplayName("9명 중 2명은 36가지, 3명은 84가지를 빠짐없이 센다")
    void countsAll() {
        TeamBoard board = board(LongStream.rangeClosed(1, 9)
                .mapToObj(i -> person(i, BACKEND, 9, 50, JAVA)).toArray(TeamBoard.Candidate[]::new));

        assertThat(finder.best(board, board.candidates(), List.of(), 2, 3).total()).isEqualTo(36);
        assertThat(finder.best(board, board.candidates(), List.of(), 3, 3).total()).isEqualTo(84);
        assertThatThrownBy(() -> finder.best(board, board.candidates(), List.of(), 4, 3)).isInstanceOf(IllegalArgumentException.class);
    }
}
