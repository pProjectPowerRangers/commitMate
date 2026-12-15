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
            - 팀이 이미 가진 기술만 있는 지원자라면, 그렇다고 담담하게 말해.
            - 두 문장만 쓰고 다른 말(인사, 머리말, 따옴표, 목록 기호)은 붙이지 마.
            """;

    static String user(ReasonEvidence e) {
        String skills = e.skills().stream()
                .map(s -> "- %s (%s) 요구 레벨 %d, 지원자 레벨 %d, 지금 팀 최고 레벨 %d → %s".formatted(
                        s.name(), s.mandatory() ? "필수" : "우대",
                        s.requiredLevel(), s.applicantLevel(), s.teamMaxLevel(), effectText(s.effect())))
                .collect(Collectors.joining("\n"));
        String reasons = e.reasons().isEmpty()
                ? "- (없음)"
                : e.reasons().stream().map(r -> "- " + r).collect(Collectors.joining("\n"));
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
                규칙 기반 추천 이유:
                %s
                </근거>
                """.formatted(e.roleName(), contribution, e.coverageBefore(), e.coverageAfter(),
                e.matchScore(), skills, reasons);
    }

    private static String effectText(String effect) {
        if (effect == null) return "계산 안 함";
        return switch (effect) {
            case "FILLS" -> "팀의 빈칸을 채움";
            case "ALREADY_COVERED" -> "팀이 이미 충족";
            case "NO_GAIN" -> "팀 레벨을 올리지 못함";
            default -> effect;
        };
    }
}
