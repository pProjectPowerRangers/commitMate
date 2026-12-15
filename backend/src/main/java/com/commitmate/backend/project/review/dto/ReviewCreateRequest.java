package com.commitmate.backend.project.review.dto;

import com.commitmate.backend.project.review.PraiseKeyword;
import com.commitmate.backend.project.review.RegretKeyword;
import jakarta.validation.constraints.NotNull;

import java.util.Set;

/**
 * POST /api/projects/{projectId}/reviews 요청. 키워드는 enum 이름으로 보낸다.
 * 예: { "revieweeId": 7, "praises": ["FINISHES_TASKS", "CLEAN_CODE"], "regrets": [] }
 *
 * <p>개수 규칙(합쳐서 1개 이상, 각각 3개까지)은 PeerReview.write()가 검사한다.
 * 없는 키워드 이름이면 JSON을 못 읽어서 400 COMMON_001.
 *
 * @param praises 칭찬 키워드 0~3개 (빼면 0개)
 * @param regrets 아쉬움 키워드 0~3개 (빼면 0개)
 */
public record ReviewCreateRequest(
        @NotNull Long revieweeId,
        Set<PraiseKeyword> praises,
        Set<RegretKeyword> regrets
) {
}
