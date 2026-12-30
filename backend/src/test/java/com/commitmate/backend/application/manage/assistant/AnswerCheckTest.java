package com.commitmate.backend.application.manage.assistant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnswerCheckTest {

    private static final String EVIDENCE = "주말에 되는 사람? A99 {\"id\":\"A1\",\"coverageAfterJoin\":75} {\"id\":\"A12\",\"matchScore\":44}";

    @ParameterizedTest
    @ValueSource(strings = {"A1 님이 합류하면 커버리지가 75가 돼요.", "A12 님은 매칭 점수가 44예요. 2명 중 1순위예요.", "조건에 맞는 사람이 없어요."})
    @DisplayName("조회 결과에 있는 지원자와 숫자만 있으면 통과")
    void ok(String answer) {
        assertThat(AnswerCheck.problem(answer, EVIDENCE, 12)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"A2 님이 좋아요.", "A99 님이 좋아요.", "커버리지가 50점 올라요.", "", " "})
    @DisplayName("조회한 적 없는 지원자·숫자, 빈 답은 걸린다")
    void bad(String answer) {
        assertThat(AnswerCheck.problem(answer, EVIDENCE, 12)).isPresent();
    }

    @Test
    @DisplayName("너무 길거나 답이 없으면 걸린다")
    void tooLong() {
        assertThat(AnswerCheck.problem("가".repeat(AnswerCheck.MAX_LENGTH + 1), EVIDENCE, 12)).isPresent();
        assertThat(AnswerCheck.problem(null, EVIDENCE, 12)).isPresent();
    }
}
