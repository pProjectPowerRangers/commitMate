package com.commitmate.backend.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReasonPromptTest {

    @Test
    @DisplayName("근거 문서에 역할·기여도·커버리지·기술별 효과·규칙 이유가 들어간다")
    void userPromptHasEvidence() {
        ReasonEvidence e = new ReasonEvidence("프론트엔드", 100, 60, 100, 47,
                List.of(new ReasonEvidence.SkillLine("React", true, 3, 3, 0, "FILLS"),
                        new ReasonEvidence.SkillLine("Java", true, 3, 1, 3, "NO_GAIN")),
                List.of("팀에 부족한 필수 기술을 채워요: React"));

        String user = ReasonPrompt.user(e);

        assertThat(user)
                .contains("지원 역할: 프론트엔드")
                .contains("팀 기여도(남은 빈칸 중 이 사람이 채우는 비율): 100")
                .contains("지금 60 → 합류하면 100")
                .contains("- React (필수) 요구 레벨 3, 지원자 레벨 3, 지금 팀 최고 레벨 0 → 팀의 빈칸을 채움")
                .contains("- Java (필수) 요구 레벨 3, 지원자 레벨 1, 지금 팀 최고 레벨 3 → 팀 레벨을 올리지 못함")
                .contains("- 팀에 부족한 필수 기술을 채워요: React");
    }

    @Test
    @DisplayName("팀이 이미 100이면 기여도는 '없음', 규칙 이유가 없으면 '(없음)'")
    void nullContribution() {
        ReasonEvidence e = new ReasonEvidence("백엔드", null, 100, 100, 80, List.of(), List.of());

        assertThat(ReasonPrompt.user(e))
                .contains("없음 (팀이 이미 요구 기술을 모두 충족)")
                .contains("- (없음)");
    }
}
