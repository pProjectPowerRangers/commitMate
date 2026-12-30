package com.commitmate.backend.application.manage.assistant;

import com.commitmate.backend.ai.GeminiClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TeamToolsTest {

    private final TeamTools tools = new TeamTools(AssistantFixture.board(), AssistantFixture.FINDER);

    private Map<String, Object> run(String name, Map<String, Object> args) {
        return tools.run(new GeminiClient.FunctionCall("id", name, args));
    }

    @SuppressWarnings("unchecked")
    private static List<String> ids(Object rows) {
        return ((List<Map<String, Object>>) rows).stream().map(row -> (String) row.get("id")).toList();
    }

    @Test
    @DisplayName("팀 밸런스: 커버리지·부족한 기술·남은 자리")
    void balance() {
        assertThat(run("get_team_balance", Map.of())).containsEntry("coverage", 25).containsEntry("pendingApplicants", 4)
                .extractingByKey("skills").asString().contains("팀에 없음", "충족");
        assertThat(tools.steps()).containsExactly("팀 밸런스 확인");
    }

    @Test
    @DisplayName("지원자 찾기: 역할·시간대·주당 시간으로 거른다")
    void find() {
        assertThat(ids(run("find_applicants", Map.of()).get("applicants"))).containsExactly("A1", "A2", "A3", "A4");
        assertThat(ids(run("find_applicants", Map.of("timeSlot", "WEEKEND")).get("applicants"))).containsExactly("A2", "A3", "A4");
        assertThat(ids(run("find_applicants", Map.of("role", "BACKEND", "minWeeklyHours", 10)).get("applicants"))).containsExactly("A1");
        assertThat(tools.steps()).containsExactly("지원자 4명 확인", "지원자 3명 확인 (주말)", "지원자 1명 확인 (백엔드, 주 10시간 이상)");
    }

    @Test
    @DisplayName("조합 비교: 겹치는 두 사람 대신 100이 되는 조합을 찾는다")
    void compare() {
        Map<String, Object> result = run("compare_combinations", Map.of("size", 2));

        assertThat(result).containsEntry("coverageNow", 25).containsEntry("comparedCombinations", 6);
        assertThat(tools.combinations().getFirst().coverageAfter()).isEqualTo(100);
        assertThat(tools.combinations().getFirst().members()).extracting(c -> c.nickname()).containsExactly("김바다", "이산들");
        assertThat(result).containsEntry("tiedForBest", 2);
        assertThat(tools.steps()).containsExactly("2명 조합 6가지 비교, 1등 동점 2가지");
    }

    @Test
    @DisplayName("박노을(A4)을 꼭 넣으면 세 조합이 모두 75로 동점이라고 알려 준다 (12/30 실제 점검에서 AI가 한 명을 빠뜨림)")
    void compareTied() {
        Map<String, Object> result = run("compare_combinations", Map.of("size", 2, "include", List.of("A4")));

        assertThat(result).containsEntry("comparedCombinations", 3).containsEntry("tiedForBest", 3);
        assertThat(tools.combinations()).extracting(c -> c.coverageAfter()).containsExactly(75, 75, 75);
        assertThat(tools.steps()).containsExactly("2명 조합 3가지 비교, 1등 동점 3가지");
    }

    @Test
    @DisplayName("개인정보: 어떤 도구 결과에도 이름이 없다")
    void noNames() {
        String all = run("get_team_balance", Map.of()) + "" + run("find_applicants", Map.of())
                + run("compare_combinations", Map.of("size", 3)) + run("compare_combinations", Map.of("size", 2, "include", List.of("A4")));

        assertThat(all).contains("A1").doesNotContain("김바다", "이산들", "박노을", "팀장하늘");
    }

    @Test
    @DisplayName("질문 속 이름은 긴 이름부터 가린다")
    void hideNames() {
        assertThat(tools.hideNames("김바다솔이랑 김바다 중에 누가 좋아? 팀장하늘 생각은?")).isEqualTo("A2이랑 A1 중에 누가 좋아? 팀원 생각은?");
    }

    @Test
    @DisplayName("AI가 이상한 입력을 줘도 예외 대신 error를 돌려준다")
    void badInput() {
        assertThat(run("approve_applicant", Map.of("id", "A1"))).containsKey("error");
        assertThat(run("find_applicants", Map.of("role", "CEO"))).containsKey("error");
        assertThat(run("compare_combinations", Map.of())).containsKey("error");
        assertThat(run("compare_combinations", Map.of("size", 50))).containsKey("error");
        assertThat(run("compare_combinations", Map.of("size", "둘"))).containsKey("error");
        assertThat(run("compare_combinations", Map.of("size", 2, "include", List.of("A99")))).containsKey("error");
        assertThat(tools.steps()).isEmpty();
    }
}
