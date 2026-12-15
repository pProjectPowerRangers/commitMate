package com.commitmate.backend.project.review;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Set;

/**
 * 협업 온도 계산 규칙 (상세 설계 4장). DB 없이 단위 테스트할 수 있게 순수 자바로 둔다.
 *
 * <pre>
 * 사건                         온도 변화
 * 칭찬 키워드 1개              +0.1 (평가 1건당 최대 +0.3)
 * 아쉬움 키워드 1개            −0.2 (평가 1건당 최대 −0.6)
 * 프로젝트를 완료까지 함께함   +0.2
 * 진행 중인 프로젝트에서 나감  −1.0 (팀 나가기 기능이 생기면 연결)
 * </pre>
 * 온도는 0~99℃ 사이로 자른다. 자르는 일은 DB UPDATE가 한다 (UserRepository.addTemperature).
 */
public final class ReviewRules {

    public static final BigDecimal START_TEMPERATURE = new BigDecimal("36.5");
    public static final BigDecimal MIN_TEMPERATURE = BigDecimal.ZERO;
    public static final BigDecimal MAX_TEMPERATURE = new BigDecimal("99");

    public static final int MAX_PRAISES = 3;
    public static final int MAX_REGRETS = 3;

    static final BigDecimal PRAISE_STEP = new BigDecimal("0.1");
    static final BigDecimal PRAISE_CAP = new BigDecimal("0.3");
    static final BigDecimal REGRET_STEP = new BigDecimal("0.2");
    static final BigDecimal REGRET_CAP = new BigDecimal("0.6");

    public static final BigDecimal COMPLETION_BONUS = new BigDecimal("0.2");
    public static final BigDecimal LEAVE_PENALTY = new BigDecimal("-1.0");

    /** 완료 후 평가할 수 있는 기간 */
    public static final Duration REVIEW_WINDOW = Duration.ofDays(14);
    /** 이만큼 함께해야 서로 평가할 수 있다 (가짜 팀을 만들어 바로 끝내고 온도를 올리는 것 방지) */
    public static final Duration MIN_TOGETHER = Duration.ofDays(7);

    /** 프로필에 "아직 협업 기록이 적어요"를 붙이는 기준 (받은 평가 수가 이보다 적으면) */
    public static final int FEW_REVIEWS = 3;

    private ReviewRules() {
    }

    /**
     * 평가 1건이 바꾸는 온도. 칭찬·아쉬움 상한을 각각 건다 → 한 사람의 보복성 평가가 크게 영향을 주지 않는다.
     * 예: 칭찬 2개 → +0.2, 칭찬 1개·아쉬움 2개 → +0.1 − 0.4 = −0.3
     */
    public static BigDecimal delta(Set<PraiseKeyword> praises, Set<RegretKeyword> regrets) {
        BigDecimal plus = PRAISE_STEP.multiply(BigDecimal.valueOf(praises.size())).min(PRAISE_CAP);
        BigDecimal minus = REGRET_STEP.multiply(BigDecimal.valueOf(regrets.size())).min(REGRET_CAP);
        return plus.subtract(minus);
    }

    /** 평가 마감 시각 = 완료 시각 + 14일 */
    public static LocalDateTime reviewDeadline(LocalDateTime completedAt) {
        return completedAt.plus(REVIEW_WINDOW);
    }

    /** 지금 평가할 수 있는 기간인지. 완료 전(completedAt == null)이면 false, 완료 후 14일째 같은 시각까지 true */
    public static boolean isWindowOpen(LocalDateTime completedAt, LocalDateTime now) {
        return completedAt != null && !now.isAfter(reviewDeadline(completedAt));
    }

    /**
     * 두 사람이 이 팀에서 7일 이상 함께했는지. 함께한 기간 = 늦게 들어온 사람의 합류 시각 ~ 완료 시각.
     * (팀 나가기가 아직 없어서 "완료 때 둘 다 팀에 있었다"는 전제)
     */
    public static boolean togetherLongEnough(LocalDateTime joinedA, LocalDateTime joinedB, LocalDateTime completedAt) {
        LocalDateTime later = joinedA.isAfter(joinedB) ? joinedA : joinedB;
        return !Duration.between(later, completedAt).minus(MIN_TOGETHER).isNegative();
    }
}
