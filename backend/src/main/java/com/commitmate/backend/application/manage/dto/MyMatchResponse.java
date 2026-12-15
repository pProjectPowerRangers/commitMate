package com.commitmate.backend.application.manage.dto;

import java.util.List;

/**
 * GET /api/projects/{projectId}/my-match 응답 (C-9, docs/api/my-match.md).
 * 로그인한 사용자가 프로젝트 상세에서 "내가 지원하면 몇 점, 팀에 얼마나 보탬이 되나"를 미리 본다.
 *
 * <p>모양은 지원자 상세(ApplicantDetailResponse)의 일부를 그대로 쓴다 → 프론트가 같은 3색 막대·점수 컴포넌트를 재사용할 수 있다.
 * 지원자 상세와 다른 점: 지원서가 없으니 역할·동기·지원일·배지가 없고, 다른 팀원의 기술은 "팀 최고 레벨" 숫자로만 보인다.
 *
 * @param projectId        프로젝트 id
 * @param viewer           CANDIDATE(지원 전 사용자) · MEMBER(이미 팀원) · LEADER(팀장). 팀원·팀장은 기여도·커버리지·effect가 null
 * @param hasSkills        보유 기술이 하나라도 있는지. false면 화면에 "프로필에 기술을 등록하면 정확해져요"
 * @param matchScore       매칭 점수 0~100
 * @param scores           기술·관심 분야·가능 시간 부분 점수
 * @param contribution     기여도 0~100. 팀원·팀장이거나 팀이 이미 요구 기술을 다 채웠으면 null
 * @param teamFullyCovered 지금 팀 커버리지가 100이면 true → 화면 "요구 기술을 모두 충족한 팀이에요"
 * @param coverage         지금 팀 커버리지 → 내가 합류하면. CANDIDATE가 아니면 null
 * @param skills           요구 기술별 나 vs 팀 (3색 막대). effect는 CANDIDATE일 때만
 * @param summary          필수 보유·필수 미보유·시간대 일치 태그
 * @param reasons          추천 이유 문장, 중요한 순
 */
public record MyMatchResponse(
        Long projectId,
        Viewer viewer,
        boolean hasSkills,
        int matchScore,
        ApplicantDetailResponse.Scores scores,
        Integer contribution,
        boolean teamFullyCovered,
        ApplicantDetailResponse.Coverage coverage,
        List<ApplicantDetailResponse.SkillRow> skills,
        ApplicantListResponse.Summary summary,
        List<String> reasons
) {

    /** 보는 사람이 이 프로젝트와 어떤 관계인지 */
    public enum Viewer {
        CANDIDATE,  // 아직 팀원이 아님 (지원 전·검토 중·거절·취소 모두)
        MEMBER,     // 승인되어 팀에 있음
        LEADER      // 팀장
    }
}
