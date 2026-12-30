package com.commitmate.backend.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Gemini API(generateContent) 호출 공통 부분. AI 추천 이유·공고 초안·팀장 도우미가 같이 쓴다.
 *
 * <ul>
 *   <li>{@link #generate}: 한 번 묻고 글 하나를 받는다</li>
 *   <li>{@link #converse}: 도구 목록을 주고 대화를 이어 간다. 답은 글이거나 "이 도구를 불러 줘"라는 요청이다</li>
 * </ul>
 *
 * <p>약속: 정상으로 끝난 답만 돌려주고, 실패·지연·잘림이면 예외 대신 빈 값.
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
        return call(Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", system))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", user)))),
                "generationConfig", generationConfig))
                .map(Candidate::text);
    }

    /**
     * 도구를 쓸 수 있는 대화 한 번. AI는 도구를 직접 실행하지 못하고 불러 달라고 요청만 한다.
     *
     * @param contents   지금까지의 대화 (질문 → AI의 도구 요청 → 도구 결과 → …)
     * @param tools      도구 설명 목록 (이름, 설명, 입력 모양)
     * @param allowTools false면 도구를 더 못 부르고 글로만 답한다
     */
    public Optional<Turn> converse(String system, List<Map<String, Object>> contents, List<Map<String, Object>> tools,
                                   boolean allowTools, Map<String, Object> generationConfig) {
        return call(Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", system))),
                "contents", contents,
                "tools", List.of(Map.of("functionDeclarations", tools)),
                "toolConfig", Map.of("functionCallingConfig", Map.of("mode", allowTools ? "AUTO" : "NONE")),
                "generationConfig", generationConfig))
                .map(candidate -> new Turn(candidate.content(), candidate.functionCalls(), candidate.text()));
    }

    /**
     * AI의 답 한 번.
     *
     * @param content 받은 그대로의 답. 다음 요청의 대화에 고치지 않고 넣어야 한다
     *                (Gemini 3은 조각마다 붙은 thoughtSignature를 돌려받지 못하면 오류를 낸다)
     * @param calls   불러 달라고 한 도구들. 비어 있으면 text가 최종 답이다
     */
    public record Turn(Map<String, Object> content, List<FunctionCall> calls, String text) {}

    /** @param id 어떤 요청에 대한 결과인지 짝짓는 번호. 없을 수 있다 */
    public record FunctionCall(String id, String name, Map<String, Object> args) {}

    /** 요청을 보내고 정상으로 끝난 첫 번째 답을 꺼낸다. 실패하면 이유를 로그로 남기고 빈 값 */
    private Optional<Candidate> call(Map<String, Object> body) {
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
            return Optional.of(first);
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

    // ── 응답에서 쓰는 칸만 받는다: candidates[0].finishReason, candidates[0].content.parts[] ──

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GeminiResponse(List<Candidate> candidates) {}

    /** content는 converse에서 받은 그대로 돌려보내야 해서 정해진 클래스가 아니라 Map으로 받는다 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Candidate(Map<String, Object> content, String finishReason) {

        /** 답이 여러 조각(parts)으로 나뉘어 올 수 있어 이어 붙인다. thought=true는 모델의 생각이라 뺀다. 조각이 없으면 null */
        String text() {
            if (content == null || !(content.get("parts") instanceof List<?>)) return null;
            return parts()
                    .filter(part -> part.get("text") instanceof String && !Boolean.TRUE.equals(part.get("thought")))
                    .map(part -> (String) part.get("text"))
                    .collect(Collectors.joining());
        }

        List<FunctionCall> functionCalls() {
            return parts()
                    .map(part -> part.get("functionCall"))
                    .filter(Map.class::isInstance)
                    .map(call -> toCall((Map<?, ?>) call))
                    .toList();
        }

        private Stream<Map<?, ?>> parts() {
            if (content == null || !(content.get("parts") instanceof List<?> parts)) return Stream.empty();
            return parts.stream().filter(Map.class::isInstance).map(part -> (Map<?, ?>) part);
        }

        private static FunctionCall toCall(Map<?, ?> call) {
            Map<String, Object> args = new HashMap<>();
            if (call.get("args") instanceof Map<?, ?> given) given.forEach((key, value) -> args.put(String.valueOf(key), value));
            return new FunctionCall((String) call.get("id"), String.valueOf(call.get("name")), args);
        }
    }
}
