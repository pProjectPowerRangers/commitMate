package com.commitmate.backend.application.dto;

import com.commitmate.backend.application.Application;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.application.ApplicationStatus;

/**
 * 승인·거절 직후 응답 (C-3).
 *
 * <p>지원자 탭(C-5)은 이 응답만 보고 화면을 바로 바꿀 수 있다:
 * <ul>
 *   <li>status: 처리한 지원서의 새 상태 (APPROVED / REJECTED)</li>
 *   <li>projectStatus: 이번 승인으로 정원이 다 차면 CLOSED → "모집 마감" 표시</li>
 *   <li>autoRejectedCount: 마감되면서 자동으로 거절된 남은 지원서 수 → "검토 중 N명이 자동 거절됐어요" 안내</li>
 * </ul>
 */
public record ApplicationDecisionResponse(
        Long applicationId,
        ApplicationStatus status,
        ProjectStatus projectStatus,
        int autoRejectedCount
) {
    /** 트랜잭션 안에서 불러야 한다 (project가 LAZY라서) */
    public static ApplicationDecisionResponse of(Application application, int autoRejectedCount) {
        return new ApplicationDecisionResponse(
                application.getId(),
                application.getStatus(),
                application.getProject().getStatus(),
                autoRejectedCount);
    }
}
