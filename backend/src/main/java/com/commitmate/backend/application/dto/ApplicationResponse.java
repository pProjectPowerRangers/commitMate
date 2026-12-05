package com.commitmate.backend.application.dto;

import com.commitmate.backend.application.Application;
import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.skill.SkillCategory;

import java.time.LocalDateTime;

/** 지원 직후 응답. 마이페이지 "내 지원 목록"(D-5)에서도 이 모양을 쓸 수 있다 */
public record ApplicationResponse(
        Long applicationId,
        Long projectId,
        SkillCategory role,
        ApplicationStatus status,
        String motivation,
        LocalDateTime appliedAt
) {
    /** 트랜잭션 안에서 불러야 한다 (project·role이 LAZY라서 밖에서 부르면 LazyInitializationException) */
    public static ApplicationResponse from(Application application) {
        return new ApplicationResponse(
                application.getId(),
                application.getProject().getId(),
                application.getRole().getRole(),    // ProjectRole → "BACKEND"
                application.getStatus(),
                application.getMotivation(),
                application.getAppliedAt());
    }
}
