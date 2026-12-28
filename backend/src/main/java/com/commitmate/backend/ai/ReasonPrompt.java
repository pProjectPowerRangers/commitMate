package com.commitmate.backend.ai;

import java.util.stream.Collectors;

/**
 * Bedrock에 보낼 지시문(system)과 근거(user) 만들기. 네트워크 없이 테스트할 수 있게 따로 뺐다.
 */
final class ReasonPrompt {

    private ReasonPrompt() {}

    static final String SYSTEM = """
            너는 팀 빌딩 서비스 CommitMate에서 팀장에게 지원자를 설명하는 도우미야.
            아래 <근거>만 보고, 이 지원자가 지금 팀에 어떤 도움이 되는지 한국어 두 문장으로 써.

            규칙
            - 숫자를 절대 쓰지 마. 점수·레벨·퍼센트는 화면에 따로 나온다.
            - 기술 이름은 <근거>에 나온 철자 그대로만 쓰고, 근거에 없는 기술은 말하지 마.
            - 기술 이름 말고는 영어를 쓰지 마.
            - 실력을 평가하거나 사람을 깎아내리지 마. 팀 구성 관점에서만 설명해.
            - 지원자에게 없는 기술을 지원자가 가졌다고 말하지 마.
            - "요구 레벨엔 못 미침"인 기술은 채운다고 하지 말고, 보탬이 되지만 아직 부족하다고 말해.
            - 부족하다고 말해도 되는 기술은 "합류 후에도 부족한 기술"에 적힌 것뿐이야. "없음"이면 부족한 기술 이야기를 아예 하지 마.
            - "합류 후에도 부족한 기술"이 있으면, 팀이 기술을 모두 갖췄다고 말하지 마.
            - 채우거나 보태는 기술이 하나도 없으면, 새로 채우는 기술은 없다고 담담하게 말해.
            - 협업·분위기·적응·안정감처럼 <근거>에 없는 것은 짐작해서 말하지 마.
            - 두 문장만 쓰고 다른 말(인사, 머리말, 따옴표, 목록 기호)은 붙이지 마.
            """;

    static String user(ReasonEvidence e) {
        String skills = e.skills().stream()
                .map(s -> "- %s (%s) 요구 레벨 %d, 지원자 레벨 %d, 지금 팀 최고 레벨 %d → %s".formatted(
                        s.name(), s.mandatory() ? "필수" : "우대",
                        s.requiredLevel(), s.applicantLevel(), s.teamMaxLevel(), effectText(s)))
                .collect(Collectors.joining("\n"));
        String reasons = e.reasons().isEmpty()
                ? "- (없음)"
                : e.reasons().stream().map(r -> "- " + r).collect(Collectors.joining("\n"));
        // 합류 후 상태를 AI가 레벨 숫자로 추측하지 않게 우리가 계산해서 적어 준다 (팀이 이미 충족한 기술을 "부족"이라고 한 적이 있음)
        String stillLacking = e.skills().stream()
                .filter(ReasonPrompt::stillLacking)
                .map(ReasonEvidence.SkillLine::name)
                .collect(Collectors.joining(", "));
        String contribution = e.contribution() == null
                ? "없음 (팀이 이미 요구 기술을 모두 충족)"
                : String.valueOf(e.contribution());

        return """
                <근거>
                지원 역할: %s
                팀 기여도(남은 빈칸 중 이 사람이 채우는 비율): %s
                팀 커버리지: 지금 %d → 합류하면 %d
                매칭 점수: %d
                요구 기술:
                %s
                합류 후에도 부족한 기술: %s
                규칙 기반 추천 이유:
                %s
                </근거>
                """.formatted(e.roleName(), contribution, e.coverageBefore(), e.coverageAfter(),
                e.matchScore(), skills, stillLacking.isEmpty() ? "없음" : stillLacking, reasons);
    }

    /** 이 사람이 들어와도 팀 최고 레벨이 요구 레벨보다 낮은가 */
    private static boolean stillLacking(ReasonEvidence.SkillLine s) {
        return Math.max(s.teamMaxLevel(), s.applicantLevel()) < s.requiredLevel();
    }

    /**
     * 기술 한 줄의 결론. 레벨 숫자만 주면 AI가 잘못 해석해서(예: 지원자 레벨 0인데 "가지고 있다"), 말로 풀어 준다.
     * FILLS는 "팀 레벨이 올라감"이라 요구 레벨에 못 미치는 경우도 섞여 있다 → 여기서 둘로 나눈다.
     */
    private static String effectText(ReasonEvidence.SkillLine s) {
        if (s.effect() == null) return "계산 안 함";
        String text = switch (s.effect()) {
            case "FILLS" -> s.applicantLevel() >= s.requiredLevel()
                    ? "팀의 빈칸을 채움"
                    : "팀 레벨을 올리지만 요구 레벨엔 못 미침";
            case "ALREADY_COVERED" -> "팀이 이미 충족";
            case "NO_GAIN" -> "팀 레벨을 올리지 못함, 팀에 아직 부족";
            default -> s.effect();
        };
        return s.applicantLevel() == 0 ? text + " (지원자에게 없는 기술)" : text;
    }
}
