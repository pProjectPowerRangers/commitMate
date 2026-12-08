package com.commitmate.backend.application.dto;

import com.commitmate.backend.application.Application;
import com.commitmate.backend.application.ApplicationStatus;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.skill.SkillCategory;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * 마이페이지 "내 지원 내역" 한 줄 (D-5). GET /api/users/me/applications
 *
 * <p>지원 동기는 빼고, 어느 프로젝트에 어떤 역할로 지원했고 지금 어떤 상태인지만 담는다.
 * 프로젝트 상태도 같이 내려서, 화면이 "검토 중인데 모집이 마감됨" 같은 경우를 알 수 있게 한다.
 */
public record MyApplicationResponse(
        Long applicationId,
        ProjectInfo project,
        SkillCategory role,
        ApplicationStatus status,
        OffsetDateTime appliedAt     // "2026-12-08T14:10:00+09:00" (C-4 지원자 목록과 같은 형식)
) {

    /** 트랜잭션 안에서 불러야 한다 (project·role이 LAZY) */
    public static MyApplicationResponse of(Application application, ZoneId zone) {
        Project project = application.getProject();
        return new MyApplicationResponse(
                application.getId(),
                new ProjectInfo(project.getId(), project.getTitle(), project.getStatus(), project.getDeadline()),
                application.getRole().getRole(),
                application.getStatus(),
                application.getAppliedAt().atZone(zone).toOffsetDateTime());
    }

    public record ProjectInfo(Long id, String title, ProjectStatus status, LocalDate deadline) {
    }
}
