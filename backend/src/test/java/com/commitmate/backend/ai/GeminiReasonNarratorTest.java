package com.commitmate.backend.ai;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * 진짜 Gemini는 부르지 않는다. 가짜 서버(MockRestServiceServer)로
 * "무엇을 보내는가"와 "응답이 이러면 화면에 무엇이 나가는가"만 확인한다.
 */
@ExtendWith(OutputCaptureExtension.class)
class GeminiReasonNarratorTest {

    private static final String URL =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent";
    private static final String FAKE_KEY = "fake-key-for-test";
    private static final String GOOD = "팀에 없는 React를 채워 줘요. 프론트엔드 빈자리에 바로 도움이 돼요.";

    private static final ReasonEvidence EVIDENCE = new ReasonEvidence("프론트엔드", 100, 60, 100, 47,
            List.of(new ReasonEvidence.SkillLine("React", true, 3, 3, 0, "FILLS")),
            List.of("팀에 부족한 필수 기술을 채워요: React"));

    private MockRestServiceServer server;
    private GeminiReasonNarrator narrator;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(GeminiReasonNarrator.BASE_URL)
                .defaultHeader("x-goog-api-key", FAKE_KEY);
        server = MockRestServiceServer.bindTo(builder).build();
        narrator = new GeminiReasonNarrator(builder.build(), "gemini-test");
    }

    @Test
    @DisplayName("지원자가 다루는 요구 기술이 하나도 없으면 Gemini를 부르지 않고 빈 값")
    void noSkillNoCall() {
        ReasonEvidence noSkill = new ReasonEvidence("백엔드", 0, 60, 60, 12,
                List.of(new ReasonEvidence.SkillLine("Java", true, 3, 0, 3, "ALREADY_COVERED"),
                        new ReasonEvidence.SkillLine("React", true, 3, 0, 0, "NO_GAIN")),
                List.of("관심 분야가 프로젝트와 겹쳐요"));
        server.expect(ExpectedCount.never(), requestTo(URL));

        assertThat(narrator.narrate(noSkill)).isEmpty();
        server.verify();
    }

    @Test
    @DisplayName("팀이 이미 갖춘 기술이라도 지원자가 하나라도 다루면 Gemini를 부른다")
    void oneSkillStillCalls() {
        String text = "Java는 팀이 이미 갖추고 있고 지원자도 다뤄요. React는 합류해도 아직 부족해요.";
        ReasonEvidence oneSkill = new ReasonEvidence("백엔드", 0, 60, 60, 40,
                List.of(new ReasonEvidence.SkillLine("Java", true, 3, 3, 3, "ALREADY_COVERED"),
                        new ReasonEvidence.SkillLine("React", true, 3, 0, 0, "NO_GAIN")),
                List.of());
        server.expect(requestTo(URL)).andRespond(withSuccess(
                "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"" + text + "\"}]},\"finishReason\":\"STOP\"}]}",
                MediaType.APPLICATION_JSON));

        assertThat(narrator.narrate(oneSkill)).contains(text);
        server.verify();
    }

    @Test
    @DisplayName("정상 종료 + 검사 통과 → 문장 그대로, 요청 모양(주소·키 헤더·지시문·근거)도 맞다")
    void success() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", FAKE_KEY))
                .andExpect(jsonPath("$.systemInstruction.parts[0].text").value(ReasonPrompt.SYSTEM))
                .andExpect(jsonPath("$.contents[0].role").value("user"))
                .andExpect(jsonPath("$.contents[0].parts[0].text", containsString("지원 역할: 프론트엔드")))
                .andExpect(jsonPath("$.generationConfig.thinkingConfig.thinkingLevel").value("low"))
                .andRespond(json(reply("STOP", "{\"text\":\"" + GOOD + "\"}")));

        assertThat(narrator.narrate(EVIDENCE)).contains(GOOD);
        server.verify();
    }

    @Test
    @DisplayName("여러 조각으로 온 답은 이어 붙이고, 모델의 생각(thought)은 뺀다")
    void joinsPartsWithoutThought() {
        server.expect(requestTo(URL)).andRespond(json(reply("STOP", """
                {"text":"1단계: 근거를 본다","thought":true},
                {"text":"팀에 없는 React를 채워 줘요. "},
                {"text":"프론트엔드 빈자리에 바로 도움이 돼요."}""")));

        assertThat(narrator.narrate(EVIDENCE)).contains(GOOD);
    }

    @Test
    @DisplayName("숫자를 넣은 답은 검사에서 버린다")
    void guardRejects() {
        server.expect(requestTo(URL)).andRespond(json(reply("STOP", "{\"text\":\"기여도 100이라 꼭 뽑으세요.\"}")));

        assertThat(narrator.narrate(EVIDENCE)).isEmpty();
    }

    @ParameterizedTest(name = "finishReason={0}")
    @ValueSource(strings = {"MAX_TOKENS", "SAFETY", "OTHER"})
    @DisplayName("정상 종료(STOP)가 아니면 버린다")
    void notStop(String finishReason) {
        server.expect(requestTo(URL)).andRespond(json(reply(finishReason, "{\"text\":\"" + GOOD + "\"}")));

        assertThat(narrator.narrate(EVIDENCE)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}",
            "{\"candidates\":[]}",
            "{\"candidates\":[{\"finishReason\":\"STOP\"}]}",
            "JSON이 아님"})
    @DisplayName("답이 비었거나 모양이 이상해도 예외 없이 빈 값")
    void strangeResponse(String body) {
        server.expect(requestTo(URL)).andRespond(json(body));

        assertThat(narrator.narrate(EVIDENCE)).isEmpty();
    }

    @ParameterizedTest(name = "HTTP {0}")
    @ValueSource(ints = {400, 403, 404, 429, 500, 503})
    @DisplayName("Google이 오류로 답하면 빈 값, 로그에는 상태 코드만 (오류 본문에 든 키는 남기지 않는다)")
    void httpError(int status, CapturedOutput output) {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.valueOf(status))
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"message\":\"Consumer 'api_key:" + FAKE_KEY + "' has been suspended.\"}}"));

        assertThat(narrator.narrate(EVIDENCE)).isEmpty();
        assertThat(output).contains("status=" + status).doesNotContain(FAKE_KEY);
    }

    @Test
    @DisplayName("시간 초과여도 예외를 던지지 않고 빈 값, 로그에 시간 초과라고 남는다")
    void timeout(CapturedOutput output) {
        server.expect(requestTo(URL)).andRespond(withException(new SocketTimeoutException("Read timed out")));

        assertThat(narrator.narrate(EVIDENCE)).isEmpty();
        assertThat(output).contains("호출 실패 SocketTimeoutException");
    }

    private static org.springframework.test.web.client.ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }

    private static String reply(String finishReason, String parts) {
        return """
                {"candidates":[{"content":{"role":"model","parts":[%s]},"finishReason":"%s","index":0}],
                 "usageMetadata":{"totalTokenCount":300},"modelVersion":"gemini-test"}
                """.formatted(parts, finishReason);
    }
}
