package com.commitmate.backend.project.review.dto;

import com.commitmate.backend.project.review.PeerReview;

import java.util.Comparator;
import java.util.List;

/**
 * 평가 제출 결과 (POST /api/projects/{projectId}/reviews, 201). 키워드는 enum 순서대로.
 * 바뀐 온도는 내려 주지 않는다 → 평가한 사람이 상대 온도 변화로 다른 사람의 평가를 역산하지 못하게.
 */
public record ReviewResponse(
        Long reviewId,
        Long projectId,
        Long revieweeId,
        List<Keyword> praises,
        List<Keyword> regrets
) {

    public record Keyword(String code, String label) {}

    public static ReviewResponse from(PeerReview review) {
        return new ReviewResponse(
                review.getId(),
                review.getProject().getId(),
                review.getRevieweeId(),
                review.getPraises().stream()
                        .sorted(Comparator.naturalOrder())
                        .map(p -> new Keyword(p.name(), p.getLabel()))
                        .toList(),
                review.getRegrets().stream()
                        .sorted(Comparator.naturalOrder())
                        .map(r -> new Keyword(r.name(), r.getLabel()))
                        .toList());
    }
}
