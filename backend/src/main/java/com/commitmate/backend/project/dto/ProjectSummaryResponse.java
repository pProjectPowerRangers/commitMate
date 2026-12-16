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
 *
 * <p>boosted: 목록 맨 위에 고정된 부스트 공고면 true → 카드에 "상단 노출" 배지 (B-9).
 * 배지 기준은 상단 고정 기준과 같다 (노출 중이어도 3개 밖이거나 마감된 공고는 false).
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
        List<SkillSummary> skills,
        boolean boosted
) {

    /** 상단 고정과 상관없는 곳(마이페이지 등)용. boosted는 false */
    public static ProjectSummaryResponse from(Project project) {
        return from(project, false);
    }

    public static ProjectSummaryResponse from(Project project, boolean boosted) {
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
                        .toList(),
                boosted
        );
    }

    public record RoleSummary(SkillCategory role, int capacity, int remaining) {
        static RoleSummary from(ProjectRole r) {
            return new RoleSummary(r.getRole(), r.getCapacity(), r.remaining());
        }
    }

    /** 카드의 요구 기술 한 줄. 이름은 skill 테이블에서 읽는다 (목록 쿼리 수는 B-7에서 측정) */
    public record SkillSummary(Long skillId, String name, boolean required) {
        static SkillSummary from(ProjectSkill s) {
            return new SkillSummary(s.getSkillId(), s.getSkill().getName(), s.isRequired());
        }
    }
}
