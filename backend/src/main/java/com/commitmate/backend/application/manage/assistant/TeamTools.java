package com.commitmate.backend.application.manage.assistant;

import com.commitmate.backend.ai.GeminiClient;
import com.commitmate.backend.application.manage.CombinationFinder;
import com.commitmate.backend.application.manage.RoleLabel;
import com.commitmate.backend.application.manage.TeamBoard;
import com.commitmate.backend.application.manage.dto.BalanceResponse;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.SkillCategory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * AI가 부를 수 있는 도구 3개. 질문 하나마다 새로 만든다.
 *
 * <ul>
 *   <li>전부 읽기 전용이다. 승인·거절은 도구로 주지 않는다</li>
 *   <li>이름 대신 A1, A2 같은 기호를 내보낸다. 이메일·지원 동기도 넣지 않는다 (Gemini 무료 등급은 보낸 내용이 제품 개선에 쓰일 수 있음)</li>
 *   <li>AI가 준 입력은 믿지 않는다. 이상하면 예외 대신 error 문구를 돌려줘 AI가 다시 부르게 한다</li>
 * </ul>
 */
class TeamTools {

    static final int MAX_LISTED = 20;
    static final int BEST_COMBINATIONS = 3;

    private final TeamBoard board;
    private final CombinationFinder finder;
    private final List<String> steps = new ArrayList<>();
    private List<CombinationFinder.Combination> combinations = List.of();

    TeamTools(TeamBoard board, CombinationFinder finder) {
        this.board = board;
        this.finder = finder;
    }

    /** 화면에 보여 줄 "무엇을 확인했는지" */
    List<String> steps() {
        return List.copyOf(steps);
    }

    /** 마지막으로 비교한 조합. 비교한 적이 없으면 빈 목록 */
    List<CombinationFinder.Combination> combinations() {
        return combinations;
    }

    // ───────────── 도구 설명 (AI에게 보낸다) ─────────────

    static final List<Map<String, Object>> DECLARATIONS = List.of(
            declare("get_team_balance", "우리 팀의 커버리지, 요구 기술별 충족 상태, 역할별 남은 자리를 조회한다.", Map.of(), List.of()),
            declare("find_applicants", "검토 중인 지원자를 조건으로 찾는다. 한 명씩의 매칭 점수, 기여도, 합류 후 커버리지를 준다. "
                    + "조건이 없으면 전체를 기여도순으로 준다.", filters(), List.of()),
            declare("compare_combinations", "지원자 여러 명을 함께 뽑는 모든 조합을 계산해 팀 커버리지가 가장 높아지는 조합을 준다.",
                    merge(filters(), Map.of(
                            "size", Map.of("type", "integer", "minimum", 2, "maximum", CombinationFinder.MAX_SIZE, "description", "함께 뽑을 사람 수"),
                            "include", Map.of("type", "array", "items", Map.of("type", "string"), "description", "꼭 포함할 지원자 기호. 예: [\"A1\"]"))),
                    List.of("size")));

    private static Map<String, Object> filters() {
        return Map.of(
                "role", Map.of("type", "string", "enum", names(SkillCategory.values()), "description", "지원한 역할"),
                "timeSlot", Map.of("type", "string", "enum", names(TimeSlot.values()),
                        "description", "이 시간대에 활동할 수 있는 사람만. WEEKDAY_DAY 평일 낮, WEEKDAY_EVENING 평일 저녁, WEEKEND 주말"),
                "minWeeklyHours", Map.of("type", "integer", "description", "주당 이 시간 이상 낼 수 있는 사람만"));
    }

    private static Map<String, Object> declare(String name, String description, Map<String, Object> properties, List<String> required) {
        return Map.of("name", name, "description", description,
                "parametersJsonSchema", Map.of("type", "object", "properties", properties, "required", required));
    }

    private static Map<String, Object> merge(Map<String, Object> a, Map<String, Object> b) {
        Map<String, Object> merged = new LinkedHashMap<>(a);
        merged.putAll(b);
        return merged;
    }

    private static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }

    // ───────────── 실행 ─────────────

    Map<String, Object> run(GeminiClient.FunctionCall call) {
        try {
            return switch (call.name()) {
                case "get_team_balance" -> teamBalance();
                case "find_applicants" -> findApplicants(Filter.from(call.args()));
                case "compare_combinations" -> compareCombinations(call.args());
                default -> Map.of("error", "없는 도구예요: " + call.name());
            };
        } catch (IllegalArgumentException e) {
            return Map.of("error", e.getMessage());
        }
    }

    private Map<String, Object> teamBalance() {
        steps.add("팀 밸런스 확인");
        BalanceResponse balance = board.balance();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("coverage", balance.coverage() == null ? null : balance.coverage().score());
        result.put("skills", balance.skills().stream().map(s -> Map.of(
                "name", s.name(),
                "importance", "REQUIRED".equals(s.importance()) ? "필수" : "우대",
                "status", switch (s.status()) {
                    case "FULFILLED" -> "충족";
                    case "PARTIAL" -> "있지만 레벨 부족";
                    default -> "팀에 없음";
                })).toList());
        result.put("roles", balance.roles().stream()
                .map(r -> Map.of("name", r.name(), "remaining", r.remaining())).toList());
        result.put("pendingApplicants", board.candidates().size());
        return result;
    }

    private Map<String, Object> findApplicants(Filter filter) {
        List<TeamBoard.Candidate> found = board.candidates().stream().filter(filter::matches).toList();
        steps.add("지원자 " + found.size() + "명 확인" + filter.label());
        return Map.of("count", found.size(), "applicants", found.stream().limit(MAX_LISTED).map(this::describe).toList());
    }

    private Map<String, Object> describe(TeamBoard.Candidate c) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", alias(c));
        row.put("role", RoleLabel.of(c.role()));
        row.put("roleFull", c.remaining() == 0);
        row.put("matchScore", c.matchScore());
        if (c.contribution() != null) row.put("contribution", c.contribution());
        row.put("coverageAfterJoin", c.coverageAfter());
        row.put("fillsTeamGap", c.fills());
        row.put("missingRequiredSkills", c.requiredMissing());
        if (c.weeklyHours() != null) row.put("weeklyHours", c.weeklyHours());
        row.put("timeSlots", c.timeSlots().stream().sorted().map(TeamTools::label).toList());
        return row;
    }

    private Map<String, Object> compareCombinations(Map<String, Object> args) {
        Filter filter = Filter.from(args);
        Integer size = integer(args, "size");
        if (size == null || size < 2 || size > CombinationFinder.MAX_SIZE) {
            throw new IllegalArgumentException("size는 2~" + CombinationFinder.MAX_SIZE + "이어야 해요");
        }
        List<TeamBoard.Candidate> include = args.get("include") instanceof List<?> ids
                ? ids.stream().map(String::valueOf).distinct().map(this::byAlias).toList() : List.of();
        if (include.size() > size) throw new IllegalArgumentException("include가 size보다 많아요");

        CombinationFinder.Result result = finder.best(board,
                board.candidates().stream().filter(filter::matches).toList(), include, size, BEST_COMBINATIONS);
        combinations = result.best();
        // 동점이 있다는 사실은 AI가 빠뜨려도 화면에 남게 여기에도 적는다
        steps.add(size + "명 조합 " + result.total() + "가지 비교" + filter.label()
                + (result.tied() > 1 ? ", 1등 동점 " + result.tied() + "가지" : ""));

        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("coverageNow", board.balance().coverage() == null ? null : board.balance().coverage().score());
        answer.put("comparedCombinations", result.total());
        answer.put("tiedForBest", result.tied());
        answer.put("best", combinations.stream().map(c -> Map.of(
                "coverageAfterJoin", c.coverageAfter(),
                "members", c.members().stream().map(m -> Map.of(
                        "id", alias(m), "role", RoleLabel.of(m.role()), "matchScore", m.matchScore(), "fillsTeamGap", m.fills())).toList()
        )).toList());
        if (result.total() == 0) answer.put("note", "조건과 역할의 남은 자리에 맞는 조합이 없어요");
        return answer;
    }

    // ───────────── 기호 ↔ 지원자 ─────────────

    int candidateCount() {
        return board.candidates().size();
    }

    String alias(TeamBoard.Candidate c) {
        return "A" + (board.candidates().indexOf(c) + 1);
    }

    TeamBoard.Candidate byAlias(String alias) {
        return IntStream.range(0, board.candidates().size())
                .filter(i -> ("A" + (i + 1)).equalsIgnoreCase(alias.strip()))
                .mapToObj(i -> board.candidates().get(i))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("없는 지원자예요: " + alias));
    }

    /** 질문에 적힌 이름을 가린다: 지원자는 기호로, 팀원은 "팀원"으로. 긴 이름부터 바꿔야 "김민"이 "김민수"를 깨뜨리지 않는다 */
    String hideNames(String question) {
        Map<String, String> replacements = new LinkedHashMap<>();
        board.candidates().stream().filter(c -> c.nickname() != null && !c.nickname().isBlank())
                .forEach(c -> replacements.putIfAbsent(c.nickname(), alias(c)));
        board.memberNames().stream().filter(name -> !name.isBlank()).forEach(name -> replacements.putIfAbsent(name, "팀원"));
        String hidden = question;
        for (String name : replacements.keySet().stream().sorted(Comparator.comparingInt(String::length).reversed()).toList()) {
            hidden = hidden.replace(name, replacements.get(name));
        }
        return hidden;
    }

    // ───────────── 입력 읽기 ─────────────

    private record Filter(SkillCategory role, TimeSlot timeSlot, Integer minWeeklyHours) {

        static Filter from(Map<String, Object> args) {
            return new Filter(constant(SkillCategory.class, args, "role"), constant(TimeSlot.class, args, "timeSlot"),
                    integer(args, "minWeeklyHours"));
        }

        boolean matches(TeamBoard.Candidate c) {
            return (role == null || c.role() == role)
                    && (timeSlot == null || c.timeSlots().contains(timeSlot))
                    && (minWeeklyHours == null || c.weeklyHours() != null && c.weeklyHours() >= minWeeklyHours);
        }

        /** " (백엔드, 주말, 주 10시간 이상)". 조건이 없으면 빈 글 */
        String label() {
            List<String> parts = new ArrayList<>();
            if (role != null) parts.add(RoleLabel.of(role));
            if (timeSlot != null) parts.add(TeamTools.label(timeSlot));
            if (minWeeklyHours != null) parts.add("주 " + minWeeklyHours + "시간 이상");
            return parts.isEmpty() ? "" : " (" + String.join(", ", parts) + ")";
        }
    }

    private static String label(TimeSlot slot) {
        return switch (slot) {
            case WEEKDAY_DAY -> "평일 낮";
            case WEEKDAY_EVENING -> "평일 저녁";
            case WEEKEND -> "주말";
        };
    }

    private static <E extends Enum<E>> E constant(Class<E> type, Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value == null || value.toString().isBlank()) return null;
        try {
            return Enum.valueOf(type, value.toString().strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(key + "에 쓸 수 없는 값이에요: " + value);
        }
    }

    private static Integer integer(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value == null) return null;
        if (value instanceof Number number) return number.intValue();
        throw new IllegalArgumentException(key + "는 숫자여야 해요");
    }
}
