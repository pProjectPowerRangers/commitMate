package com.commitmate.backend.project.dto;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectSkill;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * POST /api/projects 요청.
 *
 * <p>여기서는 "값이 비었는지, 범위 안인지"만 본다. 날짜 순서·역할 중복 같은 규칙은 엔티티가 검사한다.
 */
public record ProjectCreateRequest(

        @NotBlank @Size(max = 100)
        String title,

        @NotBlank @Size(max = 2000)
        String description,

        @NotNull @Size(min = Project.MIN_FIELDS, max = Project.MAX_FIELDS, message = "분야는 1~3개 선택해야 합니다.")
        Set<ProjectField> fields,

        @NotNull @FutureOrPresent(message = "모집 마감일은 오늘 이후여야 합니다.")
        LocalDate deadline,

        @NotNull
        LocalDate startDate,

        @NotNull
        LocalDate endDate,

        @Min(1) @Max(40)
        int weeklyHours,

        @NotEmpty(message = "활동 시간대를 1개 이상 선택해야 합니다.")
        Set<TimeSlot> timeSlots,

        /* 팀장이 맡을 역할. roles 중 하나여야 하고, 그 역할의 1자리를 팀장이 채운다 */
        @NotNull
        SkillCategory leaderRole,

        @NotEmpty @Valid
        List<RoleRequest> roles,

        @NotEmpty @Valid
        List<SkillRequest> skills
) {

    public record RoleRequest(
            @NotNull SkillCategory role,
            @Min(1) @Max(10) int capacity
    ) {
    }

    public record SkillRequest(
            @NotNull Long skillId,
            boolean required,
            /* 안 보내면 기본값 2 */
            @Min(ProjectSkill.MIN_LEVEL) @Max(ProjectSkill.MAX_LEVEL) Integer requiredLevel
    ) {
        public int requiredLevelOrDefault() {
            return requiredLevel == null ? ProjectSkill.DEFAULT_LEVEL : requiredLevel;
        }
    }
}
