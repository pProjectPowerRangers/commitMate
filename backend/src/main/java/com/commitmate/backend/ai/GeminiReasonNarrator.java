package com.commitmate.backend.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.Optional;

/**
 * Google Gemini API로 추천 이유 2문장을 만든다. 호출과 실패 처리는 {@link GeminiClient}가 한다.
 *
 * <p>지시문({@link ReasonPrompt})·검사({@link ReasonGuard})·"실패하면 빈 값" 약속은 {@link BedrockReasonNarrator}와 같다.
 *
 * <p>무료 등급은 보낸 내용이 Google 제품 개선에 쓰일 수 있다.
 * 그래서 {@link ReasonEvidence}에 있는 것 중 역할·기술 분류·규칙 문장만 보낸다. 닉네임·이메일·지원 동기는 넣지 않는다.
 */
@Slf4j
public class GeminiReasonNarrator implements ReasonNarrator {

    public static final String BASE_URL = GeminiClient.BASE_URL;

    private static final Map<String, Object> GENERATION_CONFIG = Map.of(
            // 생각에 쓰는 토큰까지 넉넉히 잡은 값. 문장 길이는 ReasonGuard가 따로 검사한다
            "maxOutputTokens", 2048,
            // 짧은 설명 작업이라 깊게 생각할 필요가 없다 → low (Bedrock 버전의 effort LOW와 같은 이유)
            "thinkingConfig", Map.of("thinkingLevel", "low"));

    private final GeminiClient client;

    public GeminiReasonNarrator(RestClient restClient, String model) {
        this.client = new GeminiClient(restClient, model, "AI 추천 이유");
    }

    @Override
    public Optional<String> narrate(ReasonEvidence evidence) {
        // 다룰 줄 아는 요구 기술이 하나도 없으면 쓸 말이 없어서, AI가 팀이 갖춘 기술을 지원자 것처럼 말한 적이 있다(12/30 점검 5번).
        // 그래서 부르지 않는다. 화면에는 규칙으로 만든 이유만 나온다
        if (!evidence.applicantHasAnySkill()) return Optional.empty();

        Optional<String> text = client.generate(ReasonPrompt.SYSTEM, ReasonPrompt.user(evidence), GENERATION_CONFIG);
        if (text.isEmpty()) return Optional.empty();   // 이유는 GeminiClient가 이미 로그로 남겼다

        Optional<String> checked = ReasonGuard.check(text.get(), evidence.skillNames());
        if (checked.isEmpty()) log.warn("AI 추천 이유(Gemini): 검사 탈락 text={}", text.get());
        return checked;
    }
}
