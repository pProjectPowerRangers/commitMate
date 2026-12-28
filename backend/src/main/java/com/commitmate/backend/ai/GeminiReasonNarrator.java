package com.commitmate.backend.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Google Gemini API(generateContent)로 추천 이유 2문장을 만든다.
 *
 * <p>지시문({@link ReasonPrompt})·검사({@link ReasonGuard})·"실패하면 빈 값" 약속은 {@link BedrockReasonNarrator}와 같다.
 * 다른 것은 부르는 주소와 응답 모양뿐이다.
 *
 * <p>무료 등급은 보낸 내용이 Google 제품 개선에 쓰일 수 있다.
 * 그래서 {@link ReasonEvidence}에 있는 것(역할·점수·기술·규칙 문장)만 보낸다. 닉네임·이메일·지원 동기는 넣지 않는다.
 */
@Slf4j
public class GeminiReasonNarrator implements ReasonNarrator {

    public static final String BASE_URL = "https://generativelanguage.googleapis.com";

    /** 생각에 쓰는 토큰까지 넉넉히 잡은 값. 문장 길이는 ReasonGuard가 따로 검사한다 */
    private static final int MAX_OUTPUT_TOKENS = 2048;

    private final RestClient restClient;
    private final String model;

    /** @param restClient 주소·API 키 헤더·시간 제한이 이미 설정된 것 ({@link AiConfig}) */
    public GeminiReasonNarrator(RestClient restClient, String model) {
        this.restClient = restClient;
        this.model = model;
    }

    @Override
    public Optional<String> narrate(ReasonEvidence evidence) {
        try {
            GeminiResponse response = restClient.post()
                    .uri("/v1beta/models/{model}:generateContent", model)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody(evidence))
                    .retrieve()
                    .body(GeminiResponse.class);

            // 질문 자체가 안전 검사에 막히면 candidates 없이 온다
            if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
                log.warn("AI 추천 이유(Gemini): 응답에 candidates 없음");
                return Optional.empty();
            }
            Candidate first = response.candidates().getFirst();
            // STOP(정상 종료)이 아니면 버린다. MAX_TOKENS(잘림)·SAFETY(안전 거절) 등은 여기서 걸러짐
            if (!"STOP".equals(first.finishReason())) {
                log.warn("AI 추천 이유(Gemini): 정상 종료 아님 finishReason={}", first.finishReason());
                return Optional.empty();
            }
            String text = first.text();
            Optional<String> checked = ReasonGuard.check(text, evidence.skillNames());
            if (checked.isEmpty()) log.warn("AI 추천 이유(Gemini): 검사 탈락 text={}", text);
            return checked;
        } catch (RestClientResponseException e) {
            // 400·403 키 문제, 404 모델 이름 틀림, 429 무료 한도 초과, 5xx Google 쪽 문제
            // 응답 본문은 남기지 않는다: Google 오류 문구에 API 키가 들어 있을 수 있다
            log.warn("AI 추천 이유(Gemini): 호출 실패 status={}", e.getStatusCode().value());
            return Optional.empty();
        } catch (RuntimeException e) {
            // 시간 초과, 네트워크 오류, 응답 해석 실패
            // 겉 예외는 늘 RestClientException이라, 안쪽 원인 이름을 남긴다 (예: SocketTimeoutException = 시간 초과)
            log.warn("AI 추천 이유(Gemini): 호출 실패 {}", NestedExceptionUtils.getMostSpecificCause(e).getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private static Map<String, Object> requestBody(ReasonEvidence evidence) {
        return Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", ReasonPrompt.SYSTEM))),
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(Map.of("text", ReasonPrompt.user(evidence))))),
                "generationConfig", Map.of(
                        "maxOutputTokens", MAX_OUTPUT_TOKENS,
                        // 짧은 설명 작업이라 깊게 생각할 필요가 없다 → low (Bedrock 버전의 effort LOW와 같은 이유)
                        "thinkingConfig", Map.of("thinkingLevel", "low")));
    }

    // ── 응답에서 쓰는 칸만 받는다: candidates[0].finishReason, candidates[0].content.parts[].text ──

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GeminiResponse(List<Candidate> candidates) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Candidate(Content content, String finishReason) {

        /** 답이 여러 조각(parts)으로 나뉘어 올 수 있어 이어 붙인다. thought=true는 모델의 생각이라 뺀다 */
        String text() {
            if (content == null || content.parts() == null) return null;
            return content.parts().stream()
                    .filter(part -> part.text() != null && !Boolean.TRUE.equals(part.thought()))
                    .map(Part::text)
                    .collect(Collectors.joining());
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Content(List<Part> parts) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Part(String text, Boolean thought) {}
}
