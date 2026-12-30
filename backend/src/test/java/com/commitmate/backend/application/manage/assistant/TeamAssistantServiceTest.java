package com.commitmate.backend.application.manage.assistant;

import com.commitmate.backend.ai.GeminiClient;
import com.commitmate.backend.ai.draft.AiErrorCode;
import com.commitmate.backend.application.ApplyErrorCode;
import com.commitmate.backend.application.ApplyException;
import com.commitmate.backend.application.manage.TeamBoardService;
import com.commitmate.backend.global.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** AI는 정해 둔 답을 순서대로 주는 가짜. 도구 실행·검사·이름 바꾸기 흐름을 확인한다. */
class TeamAssistantServiceTest {

    private static class ScriptedModel implements AssistantModel {
        final Deque<Optional<GeminiClient.Turn>> script = new ArrayDeque<>();
        final List<List<Map<String, Object>>> sent = new ArrayList<>();
        final List<Boolean> allowed = new ArrayList<>();

        @Override
        public boolean enabled() {
            return true;
        }

        @Override
        public Optional<GeminiClient.Turn> next(String system, List<Map<String, Object>> contents,
                                                List<Map<String, Object>> tools, boolean allowTools) {
            sent.add(contents);
            allowed.add(allowTools);
            return script.removeFirst();
        }

        void says(String text) {
            script.add(Optional.of(new GeminiClient.Turn(Map.of("role", "model", "말", text), List.of(), text)));
        }

        void calls(String tool, Map<String, Object> args) {
            script.add(Optional.of(new GeminiClient.Turn(Map.of("role", "model", "도구", tool),
                    List.of(new GeminiClient.FunctionCall("call-1", tool, args)), "")));
        }
    }

    private final TeamBoardService boardService = mock(TeamBoardService.class);
    private final ScriptedModel model = new ScriptedModel();
    private final TeamAssistantService service = new TeamAssistantService(boardService, AssistantFixture.FINDER, model);

    @BeforeEach
    void setUp() {
        given(boardService.load(1L, 12L)).willReturn(AssistantFixture.board());
    }

    @Test
    @DisplayName("AI가 고른 도구를 실행해 결과를 돌려주고, 답의 기호를 이름으로 바꾼다")
    void answers() {
        model.calls("compare_combinations", Map.of("size", 2));
        model.says("A1 님과 A3 님을 함께 뽑으면 커버리지가 100이 돼요.");

        AssistantAnswer answer = service.ask(1L, 12L, "2명을 뽑는다면 누구와 누구?");

        assertThat(answer.answer()).isEqualTo("김바다 님과 이산들 님을 함께 뽑으면 커버리지가 100이 돼요.");
        assertThat(answer.steps()).containsExactly("2명 조합 6가지 비교, 1등 동점 2가지");
        assertThat(answer.applicants()).containsExactly(
                new AssistantAnswer.Applicant(301, "김바다", "백엔드", 71, 67, 75),
                new AssistantAnswer.Applicant(303, "이산들", "DevOps", 44, 33, 50));
        assertThat(answer.combinations().getFirst()).isEqualTo(new AssistantAnswer.Combination(List.of("김바다", "이산들"), 100));

        List<Map<String, Object>> second = model.sent.get(1);
        assertThat(second).hasSize(3);
        assertThat(second.get(1)).isEqualTo(Map.of("role", "model", "도구", "compare_combinations"));   // 받은 답을 그대로 돌려보냄
        assertThat(second.get(2).toString()).contains("functionResponse", "id=call-1", "coverageAfterJoin=100");
    }

    @Test
    @DisplayName("개인정보: 질문에 적은 이름·연락처도 AI에게 가지 않는다")
    void hidesPersonalInfo() {
        model.calls("find_applicants", Map.of());
        model.says("A3 님은 Docker를 채워요.");

        service.ask(1L, 12L, "이산들 어때? 연락처는 010-0000-0000이야");

        assertThat(model.sent.toString()).contains("A3 어때? 연락처는 [전화번호]이야")
                .doesNotContain("이산들", "김바다", "박노을", "팀장하늘", "010-0000");
    }

    @Test
    @DisplayName("지어낸 숫자가 있으면 한 번 다시 쓰게 하고, 고치면 그 답을 쓴다")
    void rewrites() {
        model.calls("get_team_balance", Map.of());
        model.says("커버리지가 88이에요.");
        model.says("커버리지가 25예요.");

        assertThat(service.ask(1L, 12L, "우리 팀 어때?").answer()).isEqualTo("커버리지가 25예요.");
        assertThat(model.sent.getLast().getLast().toString()).contains("88는 조회 결과에 없는 숫자야");
        assertThat(model.allowed).containsExactly(true, true, false);
    }

    @Test
    @DisplayName("다시 써도 지어내면 보여 주지 않고 AI_002")
    void stillWrong() {
        model.says("A1 님이 최고예요.");    // 도구를 한 번도 안 부르고 지원자를 말함
        model.says("A1 님이 최고예요.");

        assertFailed();
    }

    @Test
    @DisplayName("도구를 3번까지만 허락하고, 그래도 계속 부르면 AI_002")
    void tooManyRounds() {
        for (int i = 0; i < 4; i++) model.calls("get_team_balance", Map.of());

        assertFailed();
        assertThat(model.allowed).containsExactly(true, true, true, false);
    }

    @Test
    @DisplayName("AI 호출이 실패하면 AI_002")
    void modelFails() {
        model.script.add(Optional.empty());

        assertFailed();
    }

    @Test
    @DisplayName("팀장이 아니면 AI를 부르기 전에 끝난다")
    void notLeader() {
        given(boardService.load(2L, 12L)).willThrow(new ApplyException(ApplyErrorCode.NOT_LEADER, "팀장만"));

        assertThatThrownBy(() -> service.ask(2L, 12L, "우리 팀 어때?")).isInstanceOf(ApplyException.class);
        assertThat(model.sent).isEmpty();
    }

    private void assertFailed() {
        assertThatThrownBy(() -> service.ask(1L, 12L, "우리 팀 어때?")).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(AiErrorCode.ASSISTANT_FAILED));
    }
}
