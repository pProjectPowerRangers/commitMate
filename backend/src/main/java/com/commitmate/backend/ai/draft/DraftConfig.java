package com.commitmate.backend.ai.draft;

import com.commitmate.backend.ai.GeminiClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 공고 초안 설정. 기본은 꺼짐 → 로컬·테스트·CI는 키 없이 그대로 돈다. 켜는 법은 application.yml의 commitmate.ai.draft */
@Slf4j
@Configuration
public class DraftConfig {

    @Bean
    public ProjectDrafter projectDrafter(
            @Value("${commitmate.ai.draft.enabled}") boolean enabled,
            @Value("${commitmate.ai.draft.model}") String model,
            @Value("${commitmate.ai.draft.api-key}") String apiKey,
            @Value("${commitmate.ai.draft.timeout-seconds}") long timeoutSeconds) {
        if (!enabled) return new DisabledDrafter();
        if (apiKey.isBlank()) {
            log.warn("GEMINI_API_KEY가 비어 있습니다. 공고 초안 버튼이 보이지 않습니다");
            return new DisabledDrafter();
        }
        return new GeminiProjectDrafter(GeminiClient.restClient(apiKey, timeoutSeconds), model);
    }

    static class DisabledDrafter implements ProjectDrafter {
        @Override
        public boolean enabled() {
            return false;
        }

        @Override
        public Optional<RawDraft> draft(String description, LocalDate today, List<String> skillNames) {
            return Optional.empty();
        }
    }
}
