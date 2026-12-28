package com.commitmate.backend.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** AI에 보내는 근거가 계산 결과와 똑같이 분류되는지 확인한다. 줄 하나까지 전부 비교한다. */
class ReasonPromptTest {

    /** 시험 입력 10개 중 n번 (1부터) */
    private static String prompt(int number) {
        return ReasonPrompt.user(AiReasonQualityRunTest.CASES.get(number - 1).evidence());
    }

    @Test
    @DisplayName("시연 A: 부족한 기술이 없으면 '부족' 줄 자체가 없다")
    void demoA() {
        assertThat(prompt(1)).isEqualTo("""
                <근거>
                지원 역할: 프론트엔드
                새로 채우는 기술: React(필수), Docker(우대)
                팀이 이미 갖춘 기술: Java(필수), Spring Boot(필수)
                </근거>
                """);
    }

    @Test
    @DisplayName("시연 B: 팀에 있는 기술, 요구 수준에 못 미치는 보탬, 부족한 기술, 시간이 각각 다른 줄")
    void demoB() {
        assertThat(prompt(2)).isEqualTo("""
                <근거>
                지원 역할: 백엔드
                보탬이 되지만 요구 수준에는 못 미치는 기술: Docker(우대)
                팀이 이미 갖췄고 지원자도 다루는 기술: Java(필수), Spring Boot(필수)
                합류해도 팀에 부족한 기술: React(필수)
                맞는 점: 가능 시간과 시간대가 프로젝트와 맞아요
                </근거>
                """);
    }

    @Test
    @DisplayName("요구 기술이 하나도 없는 지원자: 채우는 기술이 없다고 적고, 가졌다고 오해할 줄은 없다")
    void noSkills() {
        assertThat(prompt(5)).isEqualTo("""
                <근거>
                지원 역할: 백엔드
                팀이 이미 갖춘 기술: Java(필수), Spring Boot(필수)
                합류해도 팀에 부족한 기술: React(필수), Docker(우대)
                새로 채우는 기술은 없음
                </근거>
                """);
    }

    @Test
    @DisplayName("레벨·점수 숫자는 보내지 않는다 (기술 이름에 든 숫자만 예외)")
    void noNumbers() {
        for (AiReasonQualityRunTest.Case c : AiReasonQualityRunTest.CASES) {
            assertThat(ReasonPrompt.user(c.evidence()).replace("Vue3", "")).as(c.title()).doesNotContainPattern("[0-9]");
        }
    }
}
