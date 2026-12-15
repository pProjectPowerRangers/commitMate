package com.commitmate.backend.application.manage.dto;

import com.commitmate.backend.project.dto.ProjectSummaryResponse;

import java.util.List;

/**
 * GET /api/projects/recommended 응답 (C-11, docs/api/recommended.md). 홈 "나에게 맞는 프로젝트".
 *
 * @param hasSkills 내 보유 기술이 하나라도 있는지. false면 기여도가 전부 0이라 매칭 점수 순서가 된다 → 화면에 프로필 안내
 * @param projects  최대 5개, 추천 순서 그대로 (기여도 → 매칭 점수 → 마감 빠른 순)
 */
public record RecommendedProjectsResponse(boolean hasSkills, List<Item> projects) {

    /**
     * @param project      목록 카드와 같은 모양 → 프론트 ProjectCard 재사용
     * @param matchScore   매칭 점수 0~100
     * @param contribution 기여도 0~100. 팀이 요구 기술을 다 채웠으면 null
     * @param reason       추천 이유 중 가장 중요한 문장 하나 (없으면 null)
     */
    public record Item(ProjectSummaryResponse project, int matchScore, Integer contribution, String reason) {}
}
