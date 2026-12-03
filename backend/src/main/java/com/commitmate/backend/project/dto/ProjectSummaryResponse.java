package com.commitmate.backend.project.dto;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRole;
import com.commitmate.backend.project.ProjectSkill;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.skill.SkillCategory;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/**
 * GET /api/projects 목록의 카드 한 장 (B-2). 상세(ProjectDetailResponse)보다 가볍게: 설명·팀원·시간대는 뺀다.
 *
 * <p>roles·skills·fields는 지연 로딩이라 트랜잭션 안(ProjectService)에서 만들어야 한다.
 */
public record ProjectSummaryResponse(
        Long id,
        Long leaderId,
        String title,
        List<ProjectField> fields,
        ProjectStatus status,
        LocalDate deadline,
        LocalDate startDate,
        LocalDate endDate,
        int weeklyHours,
        LocalDateTime createdAt,
        int totalRemaining,
        List<RoleSummary> roles,
        List<SkillSummary> skills
) {

    public static ProjectSummaryResponse from(Project project) {
        List<RoleSummary> roles = project.getRoles().stream()
                .sorted(Comparator.comparing(ProjectRole::getRole))
                .map(RoleSummary::from)
                .toList();
        return new ProjectSummaryResponse(
                project.getId(),
                project.getLeaderId(),
                project.getTitle(),
                project.getFields().stream().sorted().toList(),
                project.getStatus(),
                project.getDeadline(),
                project.getStartDate(),
                project.getEndDate(),
                project.getWeeklyHours(),
                project.getCreatedAt(),
                roles.stream().mapToInt(RoleSummary::remaining).sum(),
                roles,
                project.getSkills().stream()
                        .sorted(Comparator.comparing(ProjectSkill::isRequired).reversed()) // 필수 먼저
                        .map(SkillSummary::from)
                        .toList()
        );
    }

    public record RoleSummary(SkillCategory role, int capacity, int remaining) {
        static RoleSummary from(ProjectRole r) {
            return new RoleSummary(r.getRole(), r.getCapacity(), r.remaining());
        }
    }

    /** TODO(A-1 머지 후): 기술 이름 추가 (ProjectSkill이 Skill 연관관계로 바뀌면) */
    public record SkillSummary(Long skillId, boolean required) {
        static SkillSummary from(ProjectSkill s) {
            return new SkillSummary(s.getSkillId(), s.isRequired());
        }
    }
}
