package com.commitmate.backend.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import lombok.extern.slf4j.Slf4j;

import java.util.Optional;

/**
 * Amazon Bedrock의 Claude로 추천 이유 2문장을 만든다.
 *
 * <p>순서: 근거 → 지시문+근거 전송 → 응답 확인(stop_reason) → {@link ReasonGuard} 검사 → 통과한 문장만 반환.
 * 어느 단계든 실패하면 빈 값 (예외를 밖으로 던지지 않음 → 지원자 화면은 규칙 이유만으로 계속 동작).
 */
@Slf4j
public class BedrockReasonNarrator implements ReasonNarrator {

    /** 두 문장이면 충분. 너무 길게 쓰면 어차피 ReasonGuard 길이 검사에서 버려진다 */
    private static final long MAX_TOKENS = 1024;

    private final AnthropicClient client;
    private final String model;

    public BedrockReasonNarrator(AnthropicClient client, String model) {
        this.client = client;
        this.model = model;
    }

    @Override
    public Optional<String> narrate(ReasonEvidence evidence) {
        MessageCreateParams params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(MAX_TOKENS)
                // 짧은 설명 작업이라 깊게 생각할 필요가 없다 → low (응답 빨라지고 비용 줄어듦)
                .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
                .system(ReasonPrompt.SYSTEM)
                .addUserMessage(ReasonPrompt.user(evidence))
                .build();
        try {
            Message message = client.messages().create(params);
            // END_TURN(정상 종료)이 아니면 버린다. REFUSAL(안전 거절)·MAX_TOKENS(잘림)도 여기서 걸러짐
            boolean finished = message.stopReason().map(StopReason.END_TURN::equals).orElse(false);
            if (!finished) {
                log.warn("AI 추천 이유: 정상 종료 아님 stopReason={}", message.stopReason().orElse(null));
                return Optional.empty();
            }
            String text = message.content().stream()
                    .filter(ContentBlock::isText)
                    .map(block -> block.asText().text())
                    .findFirst()
                    .orElse(null);
            Optional<String> checked = ReasonGuard.check(text, evidence.skillNames());
            if (checked.isEmpty()) log.warn("AI 추천 이유: 검사 탈락 text={}", text);
            return checked;
        } catch (RuntimeException e) {
            // 시간 초과, 권한 없음(403), 요청 한도(429), 네트워크 오류 전부 여기. SDK 예외도 RuntimeException이다
            log.warn("AI 추천 이유: 호출 실패 {}", e.toString());
            return Optional.empty();
        }
    }
}
