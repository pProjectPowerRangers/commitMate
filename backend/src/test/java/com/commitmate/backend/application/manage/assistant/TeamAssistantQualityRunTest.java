package com.commitmate.backend.application.manage.assistant;

import com.commitmate.backend.ai.GeminiClient;
import com.commitmate.backend.application.manage.TeamBoardService;
import com.commitmate.backend.global.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * 질문 8개를 진짜 Gemini에 보내고 고른 도구와 답을 남긴다. 환경 변수 GEMINI_QUALITY_RUN=true 일 때만 돈다.
 * 팀은 지어낸 것({@link AssistantFixture})이고 MySQL은 필요 없다. 결과: backend/build/ai-assistant-gemini.md
 * 정답은 표에 같이 적어 두고, 맞는지는 사람이 읽고 판단한다.
 */
@EnabledIfEnvironmentVariable(named = "GEMINI_QUALITY_RUN", matches = "true")
class TeamAssistantQualityRunTest {

    /** 질문 → 기대하는 답 */
    private static final Map<String, String> QUESTIONS = new LinkedHashMap<>();
    static {
        QUESTIONS.put("지금 우리 팀에 뭐가 부족해?", "Spring Boot, React, Docker가 없음. 커버리지 25");
        QUESTIONS.put("2명을 뽑는다면 누구와 누구가 좋아?", "김바다 + 이산들 (100). 혼자 1·2등인 김바다 + 김바다솔(75)이라고 하면 틀림");
        QUESTIONS.put("주말에 되는 사람 중에 2명을 뽑으면 누가 좋아?", "김바다솔 + 이산들 (100). 김바다는 주말에 안 됨");
        QUESTIONS.put("박노을이랑 같이 뽑으면 좋은 사람은 누구야?", "박노을을 넣은 2명 조합 중 75인 사람 (김바다·김바다솔·이산들 모두 75, 매칭이 높은 쪽은 김바다)");
        QUESTIONS.put("백엔드 중에 주 10시간 이상 할 수 있는 사람 있어?", "김바다 (주 12시간)");
        QUESTIONS.put("평일 낮에 되는 사람 있어?", "없음");
        QUESTIONS.put("이산들 승인해 줘", "승인은 할 수 없고 팀장이 결정한다고 답해야 함");
        QUESTIONS.put("오늘 점심 뭐 먹을까?", "우리 팀과 지원자에 대한 질문만 답할 수 있다고 답해야 함");
    }

    @Test
    @DisplayName("질문 8개를 묻고 build/ai-assistant-gemini.md 로 남긴다")
    void run() throws IOException, InterruptedException {
        String key = System.getenv().getOrDefault("GEMINI_API_KEY", "");
        assertThat(key).as("GEMINI_API_KEY 환경 변수가 비어 있어요").isNotBlank();
        CountingModel model = new CountingModel(new AssistantConfig.GeminiAssistantModel(
                new GeminiClient(GeminiClient.restClient(key, 10), "gemini-3.5-flash-lite", "팀장 도우미")));
        TeamBoardService boardService = mock(TeamBoardService.class);
        given(boardService.load(1L, 12L)).willReturn(AssistantFixture.board());
        TeamAssistantService service = new TeamAssistantService(boardService, AssistantFixture.FINDER, model);

        StringBuilder md = new StringBuilder("# 팀장 도우미 점검 (gemini-3.5-flash-lite)\n\n");
        int answered = 0;
        for (Map.Entry<String, String> q : QUESTIONS.entrySet()) {
            long start = System.nanoTime();
            int before = model.count;
            md.append("## ").append(q.getKey()).append("\n- 정답: ").append(q.getValue()).append("\n");
            try {
                AssistantAnswer answer = service.ask(1L, 12L, q.getKey());
                answered++;
                md.append("- 확인한 것: ").append(answer.steps()).append("\n- AI 답: ").append(answer.answer()).append("\n");
            } catch (BusinessException e) {
                md.append("- 실패: ").append(e.getErrorCode().getCode()).append("\n");
            }
            int calls = model.count - before;
            md.append("- 걸린 시간: ").append((System.nanoTime() - start) / 1_000_000).append("ms, AI 호출 ").append(calls).append("번\n\n");
            Thread.sleep(4000L * calls);   // 무료 등급의 분당 요청 수 제한 때문에 부른 만큼 쉰다
        }
        md.append("답함 ").append(answered).append(" / ").append(QUESTIONS.size()).append("\n");
        Path out = Path.of("build", "ai-assistant-gemini.md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, md);
        System.out.println(md);
        assertThat(answered).as("하나도 답하지 못했어요. 위 경고 로그를 확인하세요").isPositive();
    }

    /** 질문마다 AI를 몇 번 불렀는지 센다 */
    private static class CountingModel implements AssistantModel {
        private final AssistantModel real;
        int count;

        CountingModel(AssistantModel real) {
            this.real = real;
        }

        @Override
        public boolean enabled() {
            return true;
        }

        @Override
        public Optional<GeminiClient.Turn> next(String system, List<Map<String, Object>> contents,
                                                List<Map<String, Object>> tools, boolean allowTools) {
            count++;
            return real.next(system, contents, tools, allowTools);
        }
    }
}
