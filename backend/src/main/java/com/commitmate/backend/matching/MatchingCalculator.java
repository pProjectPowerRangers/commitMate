package com.commitmate.backend.matching;

import java.util.*;
/**
 * 매칭 점수 계산기. 공식의 기호는 아래와 같다.
 *
 * <ul>
 *   <li>L = 사용자(또는 팀원)가 가진 기술 레벨 1~4, 미보유면 0</li>
 *   <li>r = 프로젝트가 요구하는 레벨 1~4 (팀장이 등록, 기본 2)</li>
 *   <li>w = 가중치. 기본 필수 3, 우대 1 ({@link ScoringWeights.SkillWeight}, application.yml)</li>
 *   <li>h = 사용자 주당 가능 시간, H = 프로젝트 기대 시간 (1~40)</li>
 * </ul>
 *
 * <p>L / r 은 요구 대비 충족 비율이고, 요구 초과분은 min(1, L/r)로 잘라 점수에 넣지 않는다.
 * <p>참고: docs/matching/scoring-rules.md "0. 기호"
 */

// 이 사람이 공고에 얼마나 맞나
public class MatchingCalculator {

    private final ScoringWeights weights;

    /** 확정 기본값(필수 3·우대 1, 60/20/20, 70/30)으로 만든다. 순수 단위 테스트용. */
    public MatchingCalculator() { this(ScoringWeights.DEFAULT); }

    /** yml에서 읽은 가중치로 만든다. Spring에서는 {@link MatchingConfig}가 이 생성자를 쓴다. */
    public MatchingCalculator(ScoringWeights weights) { this.weights = Objects.requireNonNull(weights); }

    /** skillMatch = 100 × Σ w·min(1, L/r) / Σ w */
    public Score skillMatch(List<SkillRequirement> reqs, Map<Long, Integer> userSkills) {
        Levels.checkAll(userSkills);
        return weightedFulfillment(reqs, weights.skillWeight(), s -> userSkills.getOrDefault(s, 0));
    }

    /** availability = 70 × min(1, h/H) + 30 × (시간대 겹침 ? 1 : 0). 70/30은 yml availability-points */
    public Score availabilityMatch(Availability project, Availability user) {
        Integer H = project.weeklyHours();
        if (H == null || H < 1) throw new IllegalArgumentException("project weeklyHours must be >= 1");
        if (project.slots().isEmpty()) throw new IllegalArgumentException("project slots required");
        int h = user.weeklyHours() == null ? 0 : Math.max(0, user.weeklyHours());
        boolean overlap = user.slots().stream().anyMatch(project.slots()::contains);
        var p = weights.availabilityPoints();
        return Score.of((long) p.hours() * Math.min(h, H) + (overlap ? (long) p.slot() * H : 0), H);
    }

    /**
     * interestMatch = 100 × (프로젝트 분야 중 지원자 관심 분야와 겹친 개수) / (프로젝트 분야 개수)
     *
     * <p>분모가 "프로젝트 분야 개수"라서 지원자가 관심 분야를 많이 골라도 점수가 깎이지 않는다.
     * <br>예: 프로젝트 AI·WEB → 지원자 AI·WEB·GAME 100, AI 50, GAME 0
     * <p>1/3처럼 나누어떨어지지 않아도 정확한 분수로 들고 있고, 표시할 때만 반올림 (33.33… → 33)
     *
     * @param projectFields 프로젝트 분야 1~3개 (개수 검사는 B-1 등록 API). 비어 있으면 예외.
     *                      TODO(ProjectField): enum 전환 (이슈 #3, B-1 머지 후)
     * @param userInterests 지원자 관심 분야. null이면 미입력 → 0점
     */
    public Score interestMatch(Set<String> projectFields, Set<String> userInterests) {
        if (projectFields == null || projectFields.isEmpty()) throw new IllegalArgumentException("at least one project field");     // 프로젝트 분야가 없거나 0개면 에러. 0으로 나누는 걸 막음.
        if (userInterests == null) return Score.ZERO;       // 지원자가 관심 분야를 안 적었으면(null) 바로 0점.
        // 프로젝트 분야를 하나씩 꺼내서(stream) → 지원자 관심 분야에 있는 것만 남기고(filter(userInterests::contains)) → 남은 개수를 셈(count).
        // 예: 프로젝트 AI·WEB, 지원자 AI·GAME → AI만 남아서 1.
        long overlap = projectFields.stream().filter(userInterests::contains).count();
        return Score.of(100 * overlap, projectFields.size());   // 100 × 겹친 개수 / 프로젝트 분야 수를 분수 그대로 만듦.
    }

    /** matchScore = 0.6 skill + 0.2 interest + 0.2 availability. 60/20/20은 yml match-ratio */
    public Score matchScore(Score skill, Score interest, Score availability) {
        var r = weights.matchRatio();
        return skill.times(r.skill(), 100).plus(interest.times(r.interest(), 100)).plus(availability.times(r.availability(), 100));
    }

    static Score weightedFulfillment(List<SkillRequirement> reqs, ScoringWeights.SkillWeight w,
                                     java.util.function.ToIntFunction<Long> level) {
        if (reqs == null || reqs.isEmpty()) throw new IllegalArgumentException("at least one skill requirement");
        // 같은 skillId가 두 번 들어오면 가중치가 두 번 더해져 점수가 조용히 틀어진다 (예: React만 가진 사람 50 → 33)
        if (reqs.stream().map(SkillRequirement::skillId).distinct().count() != reqs.size())
            throw new IllegalArgumentException("duplicate skillId in requirements");
        long n = 0, d = 0;
        for (SkillRequirement r : reqs) {
            int L = level.applyAsInt(r.skillId());
            n += (long) w.of(r) * Math.min(L, r.requiredLevel()) * (Levels.LCM / r.requiredLevel());
            d += (long) w.of(r) * Levels.LCM;
        }
        return Score.of(100 * n, d);
    }
}
