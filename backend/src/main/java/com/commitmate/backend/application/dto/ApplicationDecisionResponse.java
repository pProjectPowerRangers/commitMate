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
public record ApplicationDecisionResponse(  // 지원자 탭 화면이 이 응답 하나만 보고 바로 화면을 바꿀 수 있게.
        Long applicationId,         // 어떤 카드 바꿀지?
        ApplicationStatus status,   // 승인된/거절된 중에 뭐?
        ProjectStatus projectStatus,    // CLOSED면 상단에 '모집 마감' 표시
        int autoRejectedCount       // 값이 2면 '검토 중이던 2명이 자동 거절 됐어요'라고 안내
) {
    /** 트랜잭션 안에서 불러야 한다 (application.getProject()는 LAZY라서, 실제로 쓸 때 DB에서 가져옴. 트랜잭션 끝난 뒤에 부르면 가져올 수 없기 때문.) */
    // 왜 ApplicationResponse를 안 쓰고 새로 만들었나?
    // ApplicationResponse는 "지원서 내용"(역할, 동기, 지원일)을 보여 주는 용도.
    // 승인 직후엔 동기를 다시 보여 줄 필요가 없고, 대신 "프로젝트에 무슨 일이 생겼나"가 필요.
    // 용도가 다르면 응답도 나누는 게, 한쪽을 고칠 때 다른 화면이 깨지지 않아서 좋음.
    public static ApplicationDecisionResponse of(Application application, int autoRejectedCount) {
        return new ApplicationDecisionResponse(
                application.getId(),
                application.getStatus(),
                application.getProject().getStatus(),
                autoRejectedCount);
    }
}
