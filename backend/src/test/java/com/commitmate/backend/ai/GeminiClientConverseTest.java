package com.commitmate.backend.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** 도구를 쓰는 대화의 요청·응답 모양. 진짜 Gemini는 부르지 않는다. */
class GeminiClientConverseTest {

    private static final String URL = GeminiClient.BASE_URL + "/v1beta/models/gemini-test:generateContent";
    private static final List<Map<String, Object>> TOOLS = List.of(Map.of("name", "get_team_balance", "description", "팀 조회"));

    private final RestClient.Builder builder = RestClient.builder().baseUrl(GeminiClient.BASE_URL);
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final GeminiClient client = new GeminiClient(builder.build(), "gemini-test", "테스트");

    @Test
    @DisplayName("도구 요청을 읽고, 받은 답을 thoughtSignature까지 그대로 다음 요청에 넣을 수 있다")
    void functionCall() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.tools[0].functionDeclarations[0].name").value("get_team_balance"))
                .andExpect(jsonPath("$.toolConfig.functionCallingConfig.mode").value("AUTO"))
                .andRespond(withSuccess("""
                        {"candidates":[{"finishReason":"STOP","content":{"role":"model","parts":[
                          {"functionCall":{"id":"c1","name":"get_team_balance","args":{"size":2}},"thoughtSignature":"서명"}]}}]}""",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.contents[1].parts[0].thoughtSignature").value("서명"))
                .andExpect(jsonPath("$.contents[1].parts[0].functionCall.id").value("c1"))
                .andExpect(jsonPath("$.toolConfig.functionCallingConfig.mode").value("NONE"))
                .andRespond(withSuccess("""
                        {"candidates":[{"finishReason":"STOP","content":{"role":"model","parts":[{"text":"답이에요."}]}}]}""",
                        MediaType.APPLICATION_JSON));
        Map<String, Object> question = Map.of("role", "user", "parts", List.of(Map.of("text", "질문")));

        GeminiClient.Turn first = client.converse("지시", List.of(question), TOOLS, true, Map.of()).orElseThrow();
        assertThat(first.calls()).containsExactly(new GeminiClient.FunctionCall("c1", "get_team_balance", Map.of("size", 2)));

        GeminiClient.Turn second = client.converse("지시", List.of(question, first.content()), TOOLS, false, Map.of()).orElseThrow();
        assertThat(second.calls()).isEmpty();
        assertThat(second.text()).isEqualTo("답이에요.");
        server.verify();
    }
}
