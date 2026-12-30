package com.commitmate.backend.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Gemini API(generateContent) 호출 공통 부분. AI 추천 이유와 공고 초안이 같이 쓴다.
 *
 * <p>약속: 정상으로 끝난 답의 글만 돌려주고, 실패·지연·잘림이면 예외 대신 빈 값.
 * 받은 글이 쓸 만한지는 부르는 쪽이 검사한다.
 */
@Slf4j
public class GeminiClient {

    public static final String BASE_URL = "https://generativelanguage.googleapis.com";

    private final RestClient restClient;
    private final String model;
    private final String label;

    /**
     * @param restClient 주소·API 키 헤더·시간 제한이 이미 설정된 것
     * @param label      로그에 붙일 기능 이름 (예: "AI 추천 이유")
     */
    public GeminiClient(RestClient restClient, String model, String label) {
        this.restClient = restClient;
        this.model = model;
        this.label = label;
    }

    public static RestClient restClient(String apiKey, long timeoutSeconds) {
        SimpleClientHttpRequestFactory timeout = new SimpleClientHttpRequestFactory();
        timeout.setConnectTimeout(Duration.ofSeconds(3));              // Google 서버에 연결될 때까지
        timeout.setReadTimeout(Duration.ofSeconds(timeoutSeconds));    // 답을 기다리는 시간. 다시 시도하지 않는다
        return RestClient.builder()
                .baseUrl(BASE_URL)
                .requestFactory(timeout)
                // 키는 주소(?key=)가 아니라 헤더로 보낸다: 주소는 로그나 오류 메시지에 남기 쉽다
                .defaultHeader("x-goog-api-key", apiKey)
                .build();
    }

    /** @param generationConfig 최대 길이, 생각 깊이, 응답 형식 등 */
    public Optional<String> generate(String system, String user, Map<String, Object> generationConfig) {
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", system))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", user)))),
                "generationConfig", generationConfig);
        try {
            GeminiResponse response = restClient.post()
                    .uri("/v1beta/models/{model}:generateContent", model)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(GeminiResponse.class);

            // 질문 자체가 안전 검사에 막히면 candidates 없이 온다
            if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
                log.warn("{}(Gemini): 응답에 candidates 없음", label);
                return Optional.empty();
            }
            Candidate first = response.candidates().getFirst();
            // STOP(정상 종료)이 아니면 버린다. MAX_TOKENS(잘림)·SAFETY(안전 거절) 등은 여기서 걸러짐
            if (!"STOP".equals(first.finishReason())) {
                log.warn("{}(Gemini): 정상 종료 아님 finishReason={}", label, first.finishReason());
                return Optional.empty();
            }
            return Optional.ofNullable(first.text());
        } catch (RestClientResponseException e) {
            // 400·403 키 문제, 404 모델 이름 틀림, 429 무료 한도 초과, 5xx Google 쪽 문제
            // 응답 본문은 남기지 않는다: Google 오류 문구에 API 키가 들어 있을 수 있다
            log.warn("{}(Gemini): 호출 실패 status={}", label, e.getStatusCode().value());
            return Optional.empty();
        } catch (RuntimeException e) {
            // 시간 초과, 네트워크 오류, 응답 해석 실패
            // 겉 예외는 늘 RestClientException이라, 안쪽 원인 이름을 남긴다 (예: SocketTimeoutException = 시간 초과)
            log.warn("{}(Gemini): 호출 실패 {}", label, NestedExceptionUtils.getMostSpecificCause(e).getClass().getSimpleName());
            return Optional.empty();
        }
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
