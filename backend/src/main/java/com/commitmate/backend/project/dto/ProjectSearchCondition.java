package com.commitmate.backend.project.dto;

import com.commitmate.backend.common.ProjectField;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * GET /api/projects 검색 조건 (B-2). 모든 값은 선택이고, 비어 있으면 그 조건은 걸지 않는다.
 *
 * <p>여러 조건을 같이 주면 AND로 걸린다. 한 조건 안의 여러 값(field 여러 개, skillIds 여러 개)은 OR이다.
 */
public record ProjectSearchCondition(

        @Schema(description = "제목·설명에서 찾을 단어 (대소문자 무시)")
        String keyword,

        @Schema(description = "분야. 여러 개면 하나라도 해당하는 프로젝트")
        List<ProjectField> field,

        @Schema(description = "요구 기술 ID. 여러 개면 하나라도 요구하는 프로젝트")
        List<Long> skillIds,

        @Schema(description = "true면 모집 중(RECRUITING)이고 마감일이 지나지 않은 프로젝트만. false거나 생략하면 상태 상관없이 전체")
        Boolean recruiting
) {
    public static ProjectSearchCondition empty() {
        return new ProjectSearchCondition(null, null, null, null);
    }
}
