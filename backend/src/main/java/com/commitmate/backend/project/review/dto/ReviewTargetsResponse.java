package com.commitmate.backend.project.review.dto;

import com.commitmate.backend.skill.SkillCategory;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 평가하기 화면 (GET /api/projects/{projectId}/reviews/targets). 나를 뺀 팀원 목록과 각자 평가할 수 있는지.
 *
 * @param open           지금 평가할 수 있는 기간인지 (완료 후 14일 안)
 * @param completedAt    완료 시각. 아직 완료 전이면 null
 * @param reviewDeadline 평가 마감 시각 (완료 + 14일). 아직 완료 전이면 null
 */
public record ReviewTargetsResponse(
        Long projectId,
        String projectTitle,
        boolean open,
        OffsetDateTime completedAt,
        OffsetDateTime reviewDeadline,
        List<Target> targets
) {

    /**
     * 팀원 한 명.
     * status: REVIEWABLE(평가 가능) · REVIEWED(이미 평가함) · TOO_SHORT(함께한 기간 7일 미만) · CLOSED(기간이 아님)
     */
    public record Target(Long userId, String name, SkillCategory role, boolean leader, Status status) {}

    public enum Status { REVIEWABLE, REVIEWED, TOO_SHORT, CLOSED }
}
