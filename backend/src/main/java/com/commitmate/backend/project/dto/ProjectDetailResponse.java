package com.commitmate.backend.project.dto;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRole;
import com.commitmate.backend.project.ProjectSkill;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.team.dto.TeamMemberResponse;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/**
 * GET /api/projects/{id} 응답. 상세 화면에 요구 기술과 현재 팀 구성이 보여야 한다(완료 기준).
 *
 * <p>Set은 순서가 매번 달라질 수 있어서 enum 선언 순서로 정렬한 List로 내보낸다.
 */
public record ProjectDetailResponse(
        Long id,
        Long leaderId,
        String title,
        String description,
        List<ProjectField> fields,
        LocalDate deadline,
        LocalDate startDate,
        LocalDate endDate,
        int weeklyHours,
        List<TimeSlot> timeSlots,
        ProjectStatus status,
        LocalDateTime createdAt,
        List<RoleResponse> roles,
        List<SkillResponse> skills,
        List<TeamMemberResponse> members
) {

    public static ProjectDetailResponse of(Project project, List<TeamMemberResponse> members) {
        return new ProjectDetailResponse(
                project.getId(),
                project.getLeaderId(),
                project.getTitle(),
                project.getDescription(),
                project.getFields().stream().sorted().toList(),
                project.getDeadline(),
                project.getStartDate(),
                project.getEndDate(),
                project.getWeeklyHours(),
                project.getTimeSlots().stream().sorted().toList(),
                project.getStatus(),
                project.getCreatedAt(),
                project.getRoles().stream()
                        .sorted(Comparator.comparing(ProjectRole::getRole))
                        .map(RoleResponse::from)
                        .toList(),
                project.getSkills().stream()
                        .sorted(Comparator.comparing(ProjectSkill::isRequired).reversed()) // 필수 먼저
                        .map(SkillResponse::from)
                        .toList(),
                members
        );
    }

    public record RoleResponse(SkillCategory role, int capacity, int filled, int remaining) {
        static RoleResponse from(ProjectRole r) {
            return new RoleResponse(r.getRole(), r.getCapacity(), r.getFilled(), r.remaining());
        }
    }

    /** TODO(A-1 머지 후): 기술 이름·카테고리 추가 */
    public record SkillResponse(Long skillId, String name, boolean required, int requiredLevel) {
        static SkillResponse from(ProjectSkill s) {
            return new SkillResponse(s.getSkillId(), s.getSkill().getName(), s.isRequired(), s.getRequiredLevel());
        }
    }
}
