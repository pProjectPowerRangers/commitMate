package com.commitmate.backend.ai.draft;

import com.commitmate.backend.ai.GeminiClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Gemini에게 소개 글을 보내고 정해 둔 모양의 JSON으로 답을 받는다. */
@Slf4j
public class GeminiProjectDrafter implements ProjectDrafter {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final GeminiClient client;

    public GeminiProjectDrafter(RestClient restClient, String model) {
        this.client = new GeminiClient(restClient, model, "공고 초안");
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public Optional<RawDraft> draft(String description, LocalDate today, List<String> skillNames) {
        Map<String, Object> config = Map.of(
                "maxOutputTokens", 4096,
                "thinkingConfig", Map.of("thinkingLevel", "low"),
                "responseFormat", Map.of("text", Map.of(
                        "mimeType", "APPLICATION_JSON",
                        "schema", ProjectDraftPrompt.schema(skillNames))));
        return client.generate(ProjectDraftPrompt.SYSTEM, ProjectDraftPrompt.user(description, today), config)
                .flatMap(GeminiProjectDrafter::parse);
    }

    private static Optional<RawDraft> parse(String json) {
        try {
            return Optional.ofNullable(JSON.readValue(json, RawDraft.class));
        } catch (JacksonException e) {
            log.warn("공고 초안(Gemini): JSON 해석 실패 {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
