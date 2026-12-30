package com.commitmate.backend.application.manage.assistant;

import com.commitmate.backend.ai.GeminiClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 팀장 도우미 설정. 기본은 꺼짐. 켜는 법은 application.yml의 commitmate.ai.assistant */
@Slf4j
@Configuration
public class AssistantConfig {

    @Bean
    public AssistantModel assistantModel(
            @Value("${commitmate.ai.assistant.enabled}") boolean enabled,
            @Value("${commitmate.ai.assistant.model}") String model,
            @Value("${commitmate.ai.assistant.api-key}") String apiKey,
            @Value("${commitmate.ai.assistant.timeout-seconds}") long timeoutSeconds) {
        if (!enabled) return new DisabledModel();
        if (apiKey.isBlank()) {
            log.warn("GEMINI_API_KEY가 비어 있습니다. 팀장 AI 도우미가 보이지 않습니다");
            return new DisabledModel();
        }
        return new GeminiAssistantModel(new GeminiClient(GeminiClient.restClient(apiKey, timeoutSeconds), model, "팀장 도우미"));
    }

    record GeminiAssistantModel(GeminiClient client) implements AssistantModel {

        private static final Map<String, Object> GENERATION_CONFIG = Map.of(
                "maxOutputTokens", 2048,
                "thinkingConfig", Map.of("thinkingLevel", "low"));

        @Override
        public boolean enabled() {
            return true;
        }

        @Override
        public Optional<GeminiClient.Turn> next(String system, List<Map<String, Object>> contents,
                                                List<Map<String, Object>> tools, boolean allowTools) {
            return client.converse(system, contents, tools, allowTools, GENERATION_CONFIG);
        }
    }

    record DisabledModel() implements AssistantModel {

        @Override
        public boolean enabled() {
            return false;
        }

        @Override
        public Optional<GeminiClient.Turn> next(String system, List<Map<String, Object>> contents,
                                                List<Map<String, Object>> tools, boolean allowTools) {
            return Optional.empty();
        }
    }
}
