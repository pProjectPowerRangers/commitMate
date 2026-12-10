package com.commitmate.backend.project.dto;

import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectStatus;

/**
 * 상태 변경 응답 (B-6). C-3 승인 응답(ApplicationDecisionResponse)처럼 마감 때 자동 거절된 지원서 수를 같이 준다.
 *
 * @param autoRejectedCount 마감(CLOSED)으로 바꿀 때 거절된 검토 중 지원서 수. 시작·완료는 항상 0
 */
public record ProjectStatusResponse(
        Long projectId,
        ProjectStatus status,
        int autoRejectedCount
) {

    public static ProjectStatusResponse of(Project project, int autoRejectedCount) {
        return new ProjectStatusResponse(project.getId(), project.getStatus(), autoRejectedCount);
    }
}
