package com.commitmate.backend.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlock;
import com.anthropic.services.blocking.MessageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * 진짜 Bedrock은 부르지 않는다. SDK 클라이언트를 가짜(mock)로 바꿔서
 * "응답이 이러면 화면에 무엇이 나가는가"만 확인한다.
 */
class BedrockReasonNarratorTest {

    private static final ReasonEvidence EVIDENCE = new ReasonEvidence("프론트엔드", 100, 60, 100, 47,
            List.of(new ReasonEvidence.SkillLine("React", true, 3, 3, 0, "FILLS")),
            List.of("팀에 부족한 필수 기술을 채워요: React"));

    private MessageService messages;
    private BedrockReasonNarrator narrator;

    @BeforeEach
    void setUp() {
        AnthropicClient client = mock(AnthropicClient.class);
        messages = mock(MessageService.class);
        given(client.messages()).willReturn(messages);
        narrator = new BedrockReasonNarrator(client, "anthropic.claude-opus-5-5");
    }

    @Test
    @DisplayName("정상 종료 + 검사 통과 → 문장을 그대로 돌려준다, 요청엔 설정한 모델과 근거가 들어간다")
    void success() {
        Message answer1 = reply(StopReason.END_TURN, "팀에 없는 React를 채워 줘요. 프론트엔드 빈자리에 바로 도움이 돼요.");   // 가짜 응답은 given() 밖에서 먼저 만든다 (안에서 만들면 Mockito 설정이 꼬임)
        given(messages.create(any(MessageCreateParams.class))).willReturn(answer1);

        assertThat(narrator.narrate(EVIDENCE)).contains("팀에 없는 React를 채워 줘요. 프론트엔드 빈자리에 바로 도움이 돼요.");

        ArgumentCaptor<MessageCreateParams> sent = ArgumentCaptor.forClass(MessageCreateParams.class);
        verify(messages).create(sent.capture());
        assertThat(sent.getValue().model().asString()).isEqualTo("anthropic.claude-opus-5-5");
        assertThat(sent.getValue().messages().getFirst().content().string()).hasValueSatisfying(
                text -> assertThat(text).contains("지원 역할: 프론트엔드"));
    }

    @Test
    @DisplayName("숫자를 넣은 답은 검사에서 버린다")
    void guardRejects() {
        Message answer2 = reply(StopReason.END_TURN, "기여도 100이라 꼭 뽑으세요.");   // 가짜 응답은 given() 밖에서 먼저 만든다 (안에서 만들면 Mockito 설정이 꼬임)
        given(messages.create(any(MessageCreateParams.class))).willReturn(answer2);

        assertThat(narrator.narrate(EVIDENCE)).isEmpty();
    }

    @Test
    @DisplayName("안전 거절(REFUSAL)이나 잘림(MAX_TOKENS)이면 버린다")
    void notEndTurn() {
        Message answer3 = reply(StopReason.REFUSAL, "팀에 도움이 돼요.");   // 가짜 응답은 given() 밖에서 먼저 만든다 (안에서 만들면 Mockito 설정이 꼬임)
        given(messages.create(any(MessageCreateParams.class))).willReturn(answer3);
        assertThat(narrator.narrate(EVIDENCE)).isEmpty();

        Message answer4 = reply(StopReason.MAX_TOKENS, "팀에 도움이");   // 가짜 응답은 given() 밖에서 먼저 만든다 (안에서 만들면 Mockito 설정이 꼬임)
        given(messages.create(any(MessageCreateParams.class))).willReturn(answer4);
        assertThat(narrator.narrate(EVIDENCE)).isEmpty();
    }

    @Test
    @DisplayName("호출이 실패(시간 초과·권한 없음 등)해도 예외를 던지지 않고 빈 값")
    void callFails() {
        given(messages.create(any(MessageCreateParams.class))).willThrow(new RuntimeException("timeout"));

        assertThat(narrator.narrate(EVIDENCE)).isEmpty();
    }

    /** 가짜 응답: stopReason + 글 블록 하나 */
    private static Message reply(StopReason stopReason, String text) {
        TextBlock textBlock = mock(TextBlock.class);
        given(textBlock.text()).willReturn(text);
        ContentBlock block = mock(ContentBlock.class);
        given(block.isText()).willReturn(true);
        given(block.asText()).willReturn(textBlock);

        Message message = mock(Message.class);
        given(message.stopReason()).willReturn(Optional.of(stopReason));
        given(message.content()).willReturn(List.of(block));
        return message;
    }
}
