package com.commitmate.backend.project.review;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Set;

import static com.commitmate.backend.project.review.PraiseKeyword.*;
import static com.commitmate.backend.project.review.RegretKeyword.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 협업 온도 계산 규칙 (B-8, 상세 설계 4장). DB 없이 순수 계산만 */
@DisplayName("협업 온도 규칙 (B-8)")
class ReviewRulesTest {

    static final LocalDateTime COMPLETED = LocalDateTime.of(2026, 12, 1, 18, 0);

    @Test
    @DisplayName("칭찬 1개 +0.1, 아쉬움 1개 −0.2를 더한다")
    void delta() {
        assertThat(ReviewRules.delta(Set.of(FINISHES_TASKS), Set.of())).isEqualByComparingTo("0.1");
        assertThat(ReviewRules.delta(Set.of(), Set.of(SLOW_REPLY))).isEqualByComparingTo("-0.2");
        assertThat(ReviewRules.delta(Set.of(FINISHES_TASKS), Set.of(SLOW_REPLY, LATE))).isEqualByComparingTo("-0.3");
    }

    @Test
    @DisplayName("평가 1건의 폭은 칭찬 최대 +0.3, 아쉬움 최대 −0.6")
    void deltaRange() {
        assertThat(ReviewRules.delta(Set.of(FINISHES_TASKS, ON_TIME, QUICK_REPLY), Set.of())).isEqualByComparingTo("0.3");
        assertThat(ReviewRules.delta(Set.of(), Set.of(SLOW_REPLY, LATE, MISSES_DEADLINES))).isEqualByComparingTo("-0.6");
    }

    @Test
    @DisplayName("상세 설계 예시: 36.5℃에서 완료(+0.2) 후 칭찬 2·3·1개를 받으면 37.3℃")
    void designExample() {
        BigDecimal t = ReviewRules.START_TEMPERATURE
                .add(ReviewRules.COMPLETION_BONUS)
                .add(ReviewRules.delta(Set.of(FINISHES_TASKS, ON_TIME), Set.of()))
                .add(ReviewRules.delta(Set.of(FINISHES_TASKS, ON_TIME, QUICK_REPLY), Set.of()))
                .add(ReviewRules.delta(Set.of(FINISHES_TASKS), Set.of()));

        assertThat(t).isEqualByComparingTo("37.3");
    }

    @Test
    @DisplayName("평가 기간: 완료 전이면 닫힘, 완료 후 14일째 같은 시각까지 열림, 그 뒤 닫힘")
    void window() {
        assertThat(ReviewRules.isWindowOpen(null, COMPLETED)).isFalse();
        assertThat(ReviewRules.isWindowOpen(COMPLETED, COMPLETED)).isTrue();
        assertThat(ReviewRules.isWindowOpen(COMPLETED, COMPLETED.plusDays(14))).isTrue();
        assertThat(ReviewRules.isWindowOpen(COMPLETED, COMPLETED.plusDays(14).plusSeconds(1))).isFalse();
    }

    @Test
    @DisplayName("함께한 기간은 늦게 들어온 사람 기준으로 7일 이상이어야 한다")
    void together() {
        LocalDateTime early = COMPLETED.minusDays(30);

        assertThat(ReviewRules.togetherLongEnough(early, COMPLETED.minusDays(7), COMPLETED)).isTrue();
        assertThat(ReviewRules.togetherLongEnough(COMPLETED.minusDays(7), early, COMPLETED)).isTrue();
        assertThat(ReviewRules.togetherLongEnough(early, COMPLETED.minusDays(7).plusSeconds(1), COMPLETED)).isFalse();
    }

    @Test
    @DisplayName("평가 내용: 자기 자신·키워드 0개·한쪽 3개 초과는 만들 수 없다")
    void writeRules() {
        assertThatThrownBy(() -> PeerReview.write(null, 1L, 1L, Set.of(FINISHES_TASKS), Set.of()))
                .isInstanceOf(ReviewException.class)
                .extracting(e -> ((ReviewException) e).getErrorCode())
                .isEqualTo(ReviewErrorCode.SELF_REVIEW);
        assertThatThrownBy(() -> PeerReview.write(null, 1L, 2L, Set.of(), Set.of()))
                .extracting(e -> ((ReviewException) e).getErrorCode())
                .isEqualTo(ReviewErrorCode.NO_KEYWORD);
        assertThatThrownBy(() -> PeerReview.write(null, 1L, 2L, null, null))
                .extracting(e -> ((ReviewException) e).getErrorCode())
                .isEqualTo(ReviewErrorCode.NO_KEYWORD);
        assertThatThrownBy(() -> PeerReview.write(null, 1L, 2L,
                Set.of(FINISHES_TASKS, ON_TIME, QUICK_REPLY, GOOD_MOOD), Set.of()))
                .extracting(e -> ((ReviewException) e).getErrorCode())
                .isEqualTo(ReviewErrorCode.TOO_MANY_KEYWORDS);
    }
}
