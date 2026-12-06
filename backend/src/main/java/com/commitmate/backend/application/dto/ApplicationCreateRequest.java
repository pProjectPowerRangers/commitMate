package com.commitmate.backend.application.dto;

import com.commitmate.backend.skill.SkillCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * POST /api/projects/{projectId}/applications 요청.
 *
 * <p>500자 검사는 여기서 @Size로 하지 않고 엔티티(Application.validateMotivation)에 맡긴다.
 * @Size는 String.length()로 세서 이모지를 2자로 치기 때문에 엔티티 기준(codePoint)과 어긋난다.
 */
public record ApplicationCreateRequest(

        @Schema(description = "지원할 역할. 프로젝트가 모집하는 역할 중 하나", example = "BACKEND")
        @NotNull
        SkillCategory role,     // "BACKEND"

        @Schema(description = "지원 동기 (500자 이내)", example = "Spring으로 CRUD API를 만들어 봤고 JPA를 더 깊게 써 보고 싶어요.")
        @NotBlank
        String motivation       // "Spring으로..."
) {
}
