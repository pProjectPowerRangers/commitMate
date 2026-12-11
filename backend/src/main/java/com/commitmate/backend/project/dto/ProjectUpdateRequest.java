package com.commitmate.backend.project.dto;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectRole;
import com.commitmate.backend.project.ProjectSkill;
import com.commitmate.backend.project.dto.ProjectCreateRequest.RoleRequest;
import com.commitmate.backend.project.dto.ProjectCreateRequest.SkillRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * PUT /api/projects/{id} 요청 (B-6). 모집글 전체를 이 내용으로 바꾼다(PUT이라 빠진 항목은 "없음"으로 본다).
 *
 * <p>등록 요청과 같지만 leaderRole이 없다: 팀장 역할은 등록 때 정해지고 수정으로 바꾸지 않는다.
 * roles·skills의 한 줄 모양은 등록 요청의 RoleRequest·SkillRequest를 그대로 쓴다.
 */
public record ProjectUpdateRequest(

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

        @NotEmpty @Valid
        List<RoleRequest> roles,

        @NotEmpty @Valid
        List<SkillRequest> skills
) {

    public List<ProjectRole.Spec> roleSpecs() {
        return roles.stream().map(r -> new ProjectRole.Spec(r.role(), r.capacity())).toList();
    }

    public List<ProjectSkill.Spec> skillSpecs() {
        return skills.stream()
                .map(s -> new ProjectSkill.Spec(s.skillId(), s.required(), s.requiredLevelOrDefault()))
                .toList();
    }
}
