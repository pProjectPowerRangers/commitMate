package com.commitmate.backend.application.manage.assistant;

import com.commitmate.backend.ai.GeminiClient;
import com.commitmate.backend.ai.draft.AiErrorCode;
import com.commitmate.backend.ai.draft.ContactMasker;
import com.commitmate.backend.application.manage.CombinationFinder;
import com.commitmate.backend.application.manage.RoleLabel;
import com.commitmate.backend.application.manage.TeamBoard;
import com.commitmate.backend.application.manage.TeamBoardService;
import com.commitmate.backend.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;

/**
 * 팀장의 질문에 답한다. 흐름:
 * <pre>
 * 1. 팀과 지원자를 한 번 읽는다 (팀장이 아니면 403, AI는 부르지 않음)
 * 2. 질문 + 도구 목록을 AI에 보낸다
 * 3. AI가 도구를 불러 달라고 하면 서버가 실행해 결과를 돌려준다 → 2로 (최대 MAX_TOOL_ROUNDS번)
 * 4. AI가 글로 답하면 지어낸 지원자·숫자가 없는지 검사한다. 있으면 한 번만 다시 쓰게 한다
 * 5. 기호(A1)를 이름으로 바꿔 내보낸다
 * </pre>
 * 어디서든 실패하면 503 AI_002. 지원자 목록은 그대로 볼 수 있다.
 *
 * <p>@Transactional을 붙이지 않은 이유: AI를 기다리는 동안 DB 연결을 붙잡지 않으려고. 읽기는 1에서 끝난다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TeamAssistantService {

    static final int MAX_TOOL_ROUNDS = 3;
    /** 이 시간이 지나면 AI를 더 부르지 않는다. 진행 중이던 호출까지 더하면 최대 약 35초 */
    static final Duration TIME_LIMIT = Duration.ofSeconds(25);

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final TeamBoardService teamBoardService;
    private final CombinationFinder combinationFinder;
    private final AssistantModel model;

    public boolean enabled() {
        return model.enabled();
    }

    public AssistantAnswer ask(Long leaderId, Long projectId, String question) {
        TeamBoard board = teamBoardService.load(leaderId, projectId);
        TeamTools tools = new TeamTools(board, combinationFinder);
        String safeQuestion = ContactMasker.mask(tools.hideNames(question.strip()));
        String answer = new Conversation(tools, safeQuestion).run()
                .orElseThrow(() -> new BusinessException(AiErrorCode.ASSISTANT_FAILED));
        return toResponse(answer, tools);
    }

    /** 질문 하나의 대화. AI는 앞의 내용을 기억하지 못해서 부를 때마다 지금까지의 대화를 통째로 보낸다 */
    private class Conversation {

        private final TeamTools tools;
        private final List<Map<String, Object>> contents = new ArrayList<>();
        private final StringBuilder evidence;   // 답을 검사할 때 쓰는 근거: 질문 + 도구 결과
        private final long startedAt = System.nanoTime();

        Conversation(TeamTools tools, String question) {
            this.tools = tools;
            this.evidence = new StringBuilder(question);
            addUser(List.of(Map.of("text", question)));
        }

        Optional<String> run() {
            Optional<GeminiClient.Turn> turn = next(true);
            for (int round = 1; turn.isPresent() && !turn.get().calls().isEmpty(); round++) {
                if (round > MAX_TOOL_ROUNDS) return Optional.empty();   // 도구를 막았는데도 또 부르면 포기
                addUser(turn.get().calls().stream().map(this::execute).toList());
                turn = next(round < MAX_TOOL_ROUNDS);
            }
            if (turn.isEmpty()) return Optional.empty();

            Optional<String> problem = check(turn.get().text());
            if (problem.isEmpty()) return Optional.of(turn.get().text());

            log.warn("팀장 도우미: 답을 다시 쓰게 함 이유={}", problem.get());
            addUser(List.of(Map.of("text", problem.get() + ". 도구 결과에 있는 내용만으로 답을 다시 써.")));
            return next(false).map(GeminiClient.Turn::text)
                    .filter(text -> {
                        Optional<String> again = check(text);
                        again.ifPresent(reason -> log.warn("팀장 도우미: 검사 탈락 이유={}", reason));
                        return again.isEmpty();
                    });
        }

        private Optional<String> check(String text) {
            return AnswerCheck.problem(text, evidence.toString(), tools.candidateCount());
        }

        private Optional<GeminiClient.Turn> next(boolean allowTools) {
            if (System.nanoTime() - startedAt > TIME_LIMIT.toNanos()) {
                log.warn("팀장 도우미: 시간 제한 {}초 초과", TIME_LIMIT.toSeconds());
                return Optional.empty();
            }
            Optional<GeminiClient.Turn> turn = model.next(AssistantPrompt.SYSTEM, List.copyOf(contents), TeamTools.DECLARATIONS, allowTools);
            turn.ifPresent(t -> contents.add(t.content()));   // 받은 그대로 넣는다 (GeminiClient.Turn 설명)
            return turn;
        }

        private Map<String, Object> execute(GeminiClient.FunctionCall call) {
            Map<String, Object> result = tools.run(call);
            log.info("팀장 도우미: 도구 {} {}", call.name(), call.args());   // 이름·점수는 남기지 않는다
            evidence.append('\n').append(JSON.writeValueAsString(result));

            Map<String, Object> response = new HashMap<>(Map.of("name", call.name(), "response", result));
            if (call.id() != null) response.put("id", call.id());
            return Map.of("functionResponse", response);
        }

        private void addUser(List<Map<String, Object>> parts) {
            contents.add(Map.of("role", "user", "parts", parts));
        }
    }

    private static AssistantAnswer toResponse(String text, TeamTools tools) {
        List<TeamBoard.Candidate> mentioned = AnswerCheck.ALIAS.matcher(text).results()
                .map(match -> tools.byAlias(match.group())).distinct().toList();
        String named = AnswerCheck.ALIAS.matcher(text)
                .replaceAll(match -> Matcher.quoteReplacement(nameOf(tools.byAlias(match.group()))));
        return new AssistantAnswer(
                named.replace("**", "").strip(),
                tools.steps(),
                mentioned.stream().map(c -> new AssistantAnswer.Applicant(c.applicationId(), nameOf(c), RoleLabel.of(c.role()),
                        c.matchScore(), c.contribution(), c.coverageAfter())).toList(),
                tools.combinations().stream().map(c -> new AssistantAnswer.Combination(
                        c.members().stream().map(TeamAssistantService::nameOf).toList(), c.coverageAfter())).toList());
    }

    private static String nameOf(TeamBoard.Candidate c) {
        return c.nickname() == null ? "지원자 #" + c.applicationId() : c.nickname();
    }
}
