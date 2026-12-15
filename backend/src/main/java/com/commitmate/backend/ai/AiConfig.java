package com.commitmate.backend.ai;

import com.anthropic.bedrock.backends.BedrockMantleBackend;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * AI 추천 이유 설정. 기본은 꺼짐(Noop) → 로컬·테스트·CI는 AWS 없이 그대로 돈다.
 *
 * <p>켜는 법 (배포 서버 환경 변수)
 * <pre>
 * COMMITMATE_AI_REASON_ENABLED=true
 * AWS_REGION=ap-northeast-2                 (서울. Bedrock Mantle은 서울에서 Global 엔드포인트로 제공)
 * 자격 증명: EC2 IAM 역할(추천, 키를 서버에 두지 않음) 또는 AWS_BEARER_TOKEN_BEDROCK
 * </pre>
 * IAM 권한은 bedrock-mantle:CreateInference 하나면 된다.
 */
@Configuration
public class AiConfig {

    @Bean
    @ConditionalOnProperty(prefix = "commitmate.ai.reason", name = "enabled", havingValue = "true")
    public ReasonNarrator bedrockReasonNarrator(
            @Value("${commitmate.ai.reason.model}") String model,
            @Value("${commitmate.ai.reason.timeout-seconds}") long timeoutSeconds) {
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
