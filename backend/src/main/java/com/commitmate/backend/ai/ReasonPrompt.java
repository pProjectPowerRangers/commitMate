package com.commitmate.backend.ai;

import com.commitmate.backend.ai.ReasonEvidence.SkillLine;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * AI에 보낼 지시문(system)과 근거(user) 만들기. 네트워크 없이 테스트할 수 있게 따로 뺐다.
 *
 * <p>근거에는 레벨·점수 숫자를 넣지 않는다. 숫자를 주면 AI가 스스로 해석하다가
 * 팀이 이미 갖춘 기술을 "부족하다"고 말하는 일이 있었다(12/28 점검).
 * 그래서 판단은 여기서 끝내고, AI는 정해진 결론을 문장으로 잇기만 한다.
 */
final class ReasonPrompt {

    private ReasonPrompt() {}

    static final String SYSTEM = """
            너는 팀 빌딩 서비스 CommitMate에서 팀장에게 지원자를 설명하는 도우미야.
            <근거>에 적힌 사실만 자연스럽게 이어서 한국어 두 문장으로 써. 말투는 "~해요"로 해.

            규칙
            - <근거>에 적히지 않은 것(협업, 성장, 적응, 분위기 등)은 말하지 마.
            - 기술을 <근거>의 분류와 다르게 설명하지 마.
            - 기술 이름은 <근거>의 철자 그대로 써. 영어 이름을 한글로 바꾸지 말고, 기술 이름 말고는 영어를 쓰지 마.
            - 숫자를 쓰지 마.
            - 사람을 평가하거나 깎아내리지 마.
            - 두 문장만 쓰고 다른 말(인사, 머리말, 따옴표, 목록 기호)은 붙이지 마.

            예시
            <근거>
            지원 역할: 백엔드
            새로 채우는 기술: Kotlin(필수)
            팀이 이미 갖춘 기술: Redis(우대)
            합류해도 팀에 부족한 기술: Kafka(우대)
            </근거>
            답: 팀에 부족했던 필수 기술 Kotlin을 채워 줘요. Redis는 팀이 이미 갖추고 있고, Kafka는 합류해도 아직 부족해요.
            """;

    static String user(ReasonEvidence e) {
        StringBuilder facts = new StringBuilder("지원 역할: ").append(e.roleName()).append('\n');

        // 해당하는 기술이 없는 분류는 줄 자체를 뺀다: "부족한 기술: 없음"이라고 적어 줘도 AI가 부족한 기술을 지어낸 적이 있다
        addLine(facts, "새로 채우는 기술", e, s -> fills(s) && meetsRequired(s));
        addLine(facts, "보탬이 되지만 요구 수준에는 못 미치는 기술", e, s -> fills(s) && !meetsRequired(s));
        addLine(facts, "팀이 이미 갖췄고 지원자도 다루는 기술", e, s -> covered(s) && meetsRequired(s));
        addLine(facts, "팀이 이미 갖춘 기술", e, s -> covered(s) && !meetsRequired(s));
        addLine(facts, "합류해도 팀에 부족한 기술", e, s -> !fills(s) && !covered(s));
        if (e.skills().stream().noneMatch(ReasonPrompt::fills)) {
            facts.append("새로 채우는 기술은 없음\n");
        }

        // 규칙 이유 중 기술 문장은 위 분류와 겹치므로 빼고, 시간·관심 분야만 넣는다
        List<String> names = e.skillNames();
        e.reasons().stream()
                .filter(reason -> names.stream().noneMatch(reason::contains))
                .forEach(reason -> facts.append("맞는 점: ").append(reason).append('\n'));

        return "<근거>\n" + facts + "</근거>\n";
    }

    /** 조건에 맞는 기술이 있을 때만 "제목: React(필수), Docker(우대)" 한 줄을 붙인다 */
    private static void addLine(StringBuilder facts, String title, ReasonEvidence e, Predicate<SkillLine> condition) {
        String skills = e.skills().stream()
                .filter(condition)
                .map(s -> s.name() + (s.mandatory() ? "(필수)" : "(우대)"))
                .collect(Collectors.joining(", "));
        if (!skills.isEmpty()) facts.append(title).append(": ").append(skills).append('\n');
    }

    /** FILLS는 "팀 레벨이 올라감"이라 요구 레벨에 못 미치는 경우도 섞여 있다 → meetsRequired로 한 번 더 나눈다 */
    private static boolean fills(SkillLine s) {
        return "FILLS".equals(s.effect());
    }

    private static boolean covered(SkillLine s) {
        return "ALREADY_COVERED".equals(s.effect());
    }

    private static boolean meetsRequired(SkillLine s) {
        return s.applicantLevel() >= s.requiredLevel();
    }
}
