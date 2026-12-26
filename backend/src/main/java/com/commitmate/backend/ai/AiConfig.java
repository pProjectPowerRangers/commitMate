package com.commitmate.backend.ai;

import com.anthropic.bedrock.backends.BedrockMantleBackend;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * AI 추천 이유 설정. 기본은 꺼짐(Noop) → 로컬·테스트·CI는 AWS 없이 그대로 돈다.
 *
 * <p>켜는 법 1: Gemini (환경 변수)
 * <pre>
 * COMMITMATE_AI_REASON_ENABLED=true
 * COMMITMATE_AI_REASON_PROVIDER=gemini
 * GEMINI_API_KEY=...                        (Google AI Studio에서 발급. 코드·yml·커밋에 쓰지 않는다)
 * </pre>
 *
 * <p>켜는 법 2: Bedrock (배포 서버 환경 변수, provider 기본값)
 * <pre>
 * COMMITMATE_AI_REASON_ENABLED=true
 * AWS_REGION=ap-northeast-2                 (서울. Bedrock Mantle은 서울에서 Global 엔드포인트로 제공)
 * 자격 증명: EC2 IAM 역할(추천, 키를 서버에 두지 않음) 또는 AWS_BEARER_TOKEN_BEDROCK
 * </pre>
 * IAM 권한은 bedrock-mantle:CreateInference 하나면 된다.
 */
@Slf4j
@Configuration
public class AiConfig {

    @Bean
    @ConditionalOnProperty(prefix = "commitmate.ai.reason", name = "enabled", havingValue = "true")
    public ReasonNarrator reasonNarrator(
            @Value("${commitmate.ai.reason.provider}") String provider,
            @Value("${commitmate.ai.reason.model}") String bedrockModel,
            @Value("${commitmate.ai.reason.gemini.model}") String geminiModel,
            @Value("${commitmate.ai.reason.gemini.api-key}") String geminiApiKey,
            @Value("${commitmate.ai.reason.timeout-seconds}") long timeoutSeconds) {
        return switch (provider) {
            case "bedrock" -> bedrock(bedrockModel, timeoutSeconds);
            case "gemini" -> gemini(geminiModel, geminiApiKey, timeoutSeconds);
            // 오타를 조용히 넘기면 "켰는데 왜 안 나오지"가 되므로 시작할 때 바로 알린다
            default -> throw new IllegalStateException(
                    "commitmate.ai.reason.provider는 bedrock 또는 gemini여야 합니다: " + provider);
        };
    }

    /** API 키가 비어 있어도 서버는 켜지게 두고, 시작 로그에 경고만 남긴다 (토스 키와 같은 방식) */
    static ReasonNarrator gemini(String model, String apiKey, long timeoutSeconds) {
        if (apiKey.isBlank()) {
            log.warn("GEMINI_API_KEY가 비어 있습니다. AI 추천 이유 없이 규칙 이유만 보여 줍니다");
            return new NoopReasonNarrator();
        }
        SimpleClientHttpRequestFactory timeout = new SimpleClientHttpRequestFactory();
        timeout.setConnectTimeout(Duration.ofSeconds(3));              // Google 서버에 연결될 때까지
        timeout.setReadTimeout(Duration.ofSeconds(timeoutSeconds));    // 답을 기다리는 시간. 다시 시도하지 않는다
        RestClient restClient = RestClient.builder()
                .baseUrl(GeminiReasonNarrator.BASE_URL)
                .requestFactory(timeout)
                // 키는 주소(?key=)가 아니라 헤더로 보낸다: 주소는 로그나 오류 메시지에 남기 쉽다
                .defaultHeader("x-goog-api-key", apiKey)
                .build();
        return new GeminiReasonNarrator(restClient, model);
    }

    private static ReasonNarrator bedrock(String model, long timeoutSeconds) {
        AnthropicClient client = AnthropicOkHttpClient.builder()
                // 리전·자격 증명은 AWS 기본 규칙으로 찾는다: 환경 변수 → ~/.aws/config → EC2 인스턴스 메타데이터(IAM 역할)
                .backend(BedrockMantleBackend.fromEnv())
                .timeout(Duration.ofSeconds(timeoutSeconds))
                // 다시 시도하지 않음: 팀장이 서랍을 열고 기다리는 중이라, 실패하면 빨리 규칙 이유로 넘어가는 게 낫다
                .maxRetries(0)
                .build();
        return new BedrockReasonNarrator(client, model);
    }

    @Bean
    @ConditionalOnProperty(prefix = "commitmate.ai.reason", name = "enabled", havingValue = "false", matchIfMissing = true)
    public ReasonNarrator noopReasonNarrator() {
        return new NoopReasonNarrator();
    }
}
