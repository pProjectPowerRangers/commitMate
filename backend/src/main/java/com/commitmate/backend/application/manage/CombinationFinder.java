package com.commitmate.backend.application.manage;

import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.Score;
import com.commitmate.backend.skill.SkillCategory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * "2명을 뽑는다면 누구와 누구?" 지원자를 묶는 모든 경우를 계산해 팀 커버리지가 가장 높아지는 조합을 찾는다.
 * AI가 아니라 코드가 계산하므로 빠뜨리는 조합이 없고 같은 입력이면 늘 같은 답이다.
 *
 * <p>기여도가 높은 두 사람이 꼭 좋은 조합은 아니다. 둘이 같은 기술을 채우면 합쳐도 늘지 않는다.
 *
 * <p>순서: 합류 후 커버리지 높은 순 → 매칭 점수 합 높은 순 → 먼저 만들어진 순(지원자 탭 정렬 순)
 */
@Component
@RequiredArgsConstructor
public class CombinationFinder {

    public static final int MAX_SIZE = 3;
    /** 사람이 많으면 앞에서부터 이만큼만 본다. 60명 중 3명이면 34,220가지 */
    static final int MAX_POOL = 60;

    private final MatchingService matchingService;

    /** @param coverageAfter 이 사람들이 모두 합류했을 때 팀 커버리지 */
    public record Combination(List<TeamBoard.Candidate> members, int coverageAfter) {}

    /**
     * @param total 역할 정원에 맞는 조합 수
     * @param tied  1등과 커버리지가 같은 조합 수 (1등 포함). 2 이상이면 매칭 점수 합으로 순서를 정한 것이다
     */
    public record Result(int total, int tied, List<Combination> best) {}

    /**
     * @param pool    고를 수 있는 지원자 (조건에 맞는 사람만 걸러서 넣는다)
     * @param include 꼭 들어가야 하는 지원자. 없으면 빈 목록
     */
    public Result best(TeamBoard board, List<TeamBoard.Candidate> pool, List<TeamBoard.Candidate> include, int size, int limit) {
        if (size < 1 || size > MAX_SIZE || include.size() > size) {
            throw new IllegalArgumentException("size must be 1~" + MAX_SIZE + " and >= include");
        }
        List<TeamBoard.Candidate> others = pool.stream().filter(c -> !include.contains(c)).limit(MAX_POOL).toList();
        List<Ranked> found = new ArrayList<>();
        collect(board, others, 0, new ArrayList<>(include), size, found);

        List<Combination> best = found.stream()
                .sorted(Comparator.comparing(Ranked::coverage, Comparator.reverseOrder())      // 반올림 전 값으로 비교
                        .thenComparing(Ranked::matchSum, Comparator.reverseOrder()))
                .limit(limit)
                .map(r -> new Combination(r.members(), r.coverage().display()))
                .toList();
        // 화면에 보이는 점수(반올림한 값) 기준으로 센다
        int tied = best.isEmpty() ? 0
                : (int) found.stream().filter(r -> r.coverage().display() == best.getFirst().coverageAfter()).count();
        return new Result(found.size(), tied, best);
    }

    private record Ranked(List<TeamBoard.Candidate> members, Score coverage, int matchSum) {}

    private void collect(TeamBoard board, List<TeamBoard.Candidate> others, int from,
                         List<TeamBoard.Candidate> picked, int size, List<Ranked> found) {
        if (!fitsRoles(picked)) return;   // 자리가 없는 조합은 사람을 더 넣어도 안 되므로 여기서 멈춘다
        if (picked.size() == size) {
            List<Map<Long, Integer>> after = new ArrayList<>(board.memberSkills());
            picked.forEach(c -> after.add(c.skills()));
            found.add(new Ranked(List.copyOf(picked), matchingService.coverage(board.requirements(), after),
                    picked.stream().mapToInt(TeamBoard.Candidate::matchScore).sum()));
            return;
        }
        for (int i = from; i < others.size(); i++) {
            picked.add(others.get(i));
            collect(board, others, i + 1, picked, size, found);
            picked.removeLast();
        }
    }

    /** 같은 역할로 뽑는 사람 수가 그 역할의 남은 자리를 넘지 않는지 */
    private static boolean fitsRoles(List<TeamBoard.Candidate> picked) {
        Map<SkillCategory, Integer> count = new HashMap<>();
        return picked.stream().allMatch(c -> count.merge(c.role(), 1, Integer::sum) <= c.remaining());
    }
}
