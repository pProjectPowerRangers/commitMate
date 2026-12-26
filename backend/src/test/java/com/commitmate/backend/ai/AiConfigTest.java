package com.commitmate.backend.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** 진짜 application.yml을 읽어서, 설정값에 따라 어떤 구현이 골라지는지만 확인한다. 네트워크는 쓰지 않는다. */
class AiConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(AiConfig.class);

    @Test
    @DisplayName("아무것도 안 바꾸면 꺼짐(Noop)")
    void offByDefault() {
        runner.withPropertyValues("commitmate.ai.reason.enabled=false")
                .run(context -> assertThat(context.getBean(ReasonNarrator.class)).isInstanceOf(NoopReasonNarrator.class));
    }

    @Test
    @DisplayName("켜고 provider=gemini, 키가 있으면 Gemini")
    void gemini() {
        runner.withPropertyValues("commitmate.ai.reason.enabled=true", "commitmate.ai.reason.provider=gemini",
                        "GEMINI_API_KEY=fake-key-for-test")
                .run(context -> assertThat(context.getBean(ReasonNarrator.class)).isInstanceOf(GeminiReasonNarrator.class));
    }

    @Test
    @DisplayName("provider=gemini인데 키가 비면 서버는 켜지고 AI만 꺼진 것과 같다")
    void geminiWithoutKey() {
        runner.withPropertyValues("commitmate.ai.reason.enabled=true", "commitmate.ai.reason.provider=gemini",
                        "GEMINI_API_KEY=")
                .run(context -> assertThat(context.getBean(ReasonNarrator.class)).isInstanceOf(NoopReasonNarrator.class));
    }

    @Test
    @DisplayName("provider 오타면 서버 시작 실패")
    void unknownProvider() {
        runner.withPropertyValues("commitmate.ai.reason.enabled=true", "commitmate.ai.reason.provider=gemni")
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining("bedrock 또는 gemini").hasMessageContaining("gemni"));
    }
}
