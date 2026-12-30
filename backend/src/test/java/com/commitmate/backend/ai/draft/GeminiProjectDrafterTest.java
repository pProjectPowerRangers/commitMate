package com.commitmate.backend.ai.draft;

import com.commitmate.backend.ai.GeminiClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** 진짜 Gemini는 부르지 않는다. 가짜 서버로 보내는 모양과 받은 답 처리만 확인한다. */
class GeminiProjectDrafterTest {

    private static final String URL = GeminiClient.BASE_URL + "/v1beta/models/gemini-test:generateContent";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 30);
    private static final List<String> SKILLS = List.of("Java", "React");

    private MockRestServiceServer server;
    private GeminiProjectDrafter drafter;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(GeminiClient.BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        drafter = new GeminiProjectDrafter(builder.build(), "gemini-test");
    }

    private static String reply(String text) {
        return JsonMapper.builder().build().writeValueAsString(Map.of("candidates", List.of(Map.of(
                "finishReason", "STOP", "content", Map.of("parts", List.of(Map.of("text", text)))))));
    }

    @Test
    @DisplayName("소개 글과 기술 목록(스키마 enum)을 보내고, JSON 답을 초안으로 바꾼다")
    void success() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.contents[0].parts[0].text", containsString("출석 관리 웹")))
                .andExpect(jsonPath("$.contents[0].parts[0].text", containsString("2026-12-30")))
                .andExpect(jsonPath("$.generationConfig.responseFormat.text.mimeType").value("APPLICATION_JSON"))
                .andExpect(jsonPath("$.generationConfig.responseFormat.text.schema.properties.skills.items.properties.name.enum[1]").value("React"))
                .andRespond(withSuccess(reply("""
                        {"fields":["WEB"],"roles":[{"role":"BACKEND","capacity":2}],
                         "skills":[{"name":"Java","required":true,"requiredLevel":2}],"deadline":"2027-01-08","startDate":"","extra":"무시"}"""), MediaType.APPLICATION_JSON));

        assertThat(drafter.draft("출석 관리 웹", TODAY, SKILLS)).contains(new RawDraft(List.of("WEB"),
                List.of(new RawDraft.Role("BACKEND", 2)), List.of(new RawDraft.Skill("Java", true, 2)), "2027-01-08", "", null));
        server.verify();
    }

    @Test
    @DisplayName("AI에게 주는 칸 순서는 항상 분야 → 역할 → 기술 → 날짜")
    void schemaOrder() {
        Map<?, ?> properties = (Map<?, ?>) ProjectDraftPrompt.schema(SKILLS).get("properties");

        assertThat(properties.keySet().stream().map(Object::toString)).containsExactly("fields", "roles", "skills", "deadline", "startDate", "endDate");
    }

    @ParameterizedTest
    @ValueSource(strings = {"JSON이 아님", "null", "{\"roles\":\"글자\"}"})
    @DisplayName("답이 JSON이 아니거나 모양이 다르면 예외 없이 빈 값")
    void brokenJson(String text) {
        server.expect(requestTo(URL)).andRespond(withSuccess(reply(text), MediaType.APPLICATION_JSON));

        assertThat(drafter.draft("출석 관리 웹", TODAY, SKILLS)).isEmpty();
    }

    @Test
    @DisplayName("무료 한도 초과(429)면 빈 값")
    void rateLimited() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThat(drafter.draft("출석 관리 웹", TODAY, SKILLS)).isEmpty();
    }
}
