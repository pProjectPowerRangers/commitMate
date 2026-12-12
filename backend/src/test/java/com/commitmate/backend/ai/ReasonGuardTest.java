package com.commitmate.backend.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReasonGuardTest {

    private static final List<String> SKILLS = List.of("React", "Docker", "Spring Boot", "Vue3");

    @Test
    @DisplayName("근거의 기술 이름과 한국어만 있으면 통과, 앞뒤 공백은 지운다")
    void pass() {
        assertThat(ReasonGuard.check("  팀에 없는 React를 채워 줘요. Docker도 도움이 돼요.  ", SKILLS))
                .contains("팀에 없는 React를 채워 줘요. Docker도 도움이 돼요.");
    }

    @Test
    @DisplayName("기술 이름은 대소문자를 가리지 않고, 두 단어 이름과 숫자가 든 이름도 통과")
    void skillNameVariants() {
        assertThat(ReasonGuard.check("react와 spring boot, Vue3 경험이 있어요. 팀에 도움이 돼요.", SKILLS)).isPresent();
    }

    @Test
    @DisplayName("숫자가 있으면 버린다 (점수를 바꿔 말할 수 없게)")
    void rejectDigits() {
        assertThat(ReasonGuard.check("기여도가 90으로 높아요. React를 채워요.", SKILLS)).isEmpty();
        assertThat(ReasonGuard.check("레벨 ３이에요.", SKILLS)).isEmpty();   // 전각 숫자도
    }

    @Test
    @DisplayName("근거에 없는 기술(영어 단어)을 지어내면 버린다")
    void rejectUnknownSkill() {
        assertThat(ReasonGuard.check("React와 Kubernetes를 채워 줘요.", SKILLS)).isEmpty();
        // "Spring"만 있고 근거 이름은 "Spring Boot" → 남은 "spring"이 걸린다
        assertThat(ReasonGuard.check("Spring 경험이 있어요.", SKILLS)).isEmpty();
    }

    @Test
    @DisplayName("비었거나 null이거나 200자를 넘으면 버린다")
    void rejectEmptyOrLong() {
        assertThat(ReasonGuard.check(null, SKILLS)).isEmpty();
        assertThat(ReasonGuard.check("   ", SKILLS)).isEmpty();
        assertThat(ReasonGuard.check("가".repeat(ReasonGuard.MAX_LENGTH), SKILLS)).isPresent();
        assertThat(ReasonGuard.check("가".repeat(ReasonGuard.MAX_LENGTH + 1), SKILLS)).isEmpty();
    }
}
