package com.commitmate.backend.ai;

import java.util.List;

/**
 * AI에게 넘기는 "계산 근거". 숫자는 전부 우리 계산 엔진(matching)이 이미 정한 값이다.
 *
 * <p>일부러 넣지 않은 것
 * <ul>
 *   <li>닉네임·이메일: 개인정보를 밖(Bedrock)으로 보내지 않는다</li>
 *   <li>지원 동기: 사용자가 쓴 글이라 "앞의 지시를 무시해" 같은 문장이 섞여 들어올 수 있다(프롬프트 주입)</li>
 * </ul>
 *
 * @param roleName      지원한 역할 이름 (예: "프론트엔드")
 * @param contribution  팀 기여도 0~100 (팀이 이미 100이면 null)
 * @param coverageBefore 지금 팀 커버리지
 * @param coverageAfter 이 사람이 합류하면 커버리지
 * @param matchScore    매칭 점수 0~100
 * @param skills        요구 기술별 비교
 * @param reasons       규칙으로 만든 추천 이유 문장 (Reason.sentence())
 */
public record ReasonEvidence(
        String roleName,
        Integer contribution,
        int coverageBefore,
        int coverageAfter,
        int matchScore,
        List<SkillLine> skills,
        List<String> reasons
) {

    public ReasonEvidence {
        skills = List.copyOf(skills);
        reasons = List.copyOf(reasons);
    }

    /**
     * 요구 기술 한 줄.
     * @param effect FILLS(빈칸을 채움)·ALREADY_COVERED(팀이 이미 충족)·NO_GAIN(효과 없음)
     */
    public record SkillLine(String name, boolean mandatory, int requiredLevel,
                            int applicantLevel, int teamMaxLevel, String effect) {}

    /** 요구 기술 중 지원자가 하나라도 다루는 것이 있는가 (레벨 0 = 다룰 줄 모름) */
    public boolean applicantHasAnySkill() {
        return skills.stream().anyMatch(s -> s.applicantLevel() > 0);
    }

    /** 근거에 나온 기술 이름 전부. AI 문장 검사({@link ReasonGuard})에서 "허용된 영어 단어"로 쓴다 */
    public List<String> skillNames() {
        return skills.stream().map(SkillLine::name).toList();
    }
}
