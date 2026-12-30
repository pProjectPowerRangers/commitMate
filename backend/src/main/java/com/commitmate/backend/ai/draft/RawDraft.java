package com.commitmate.backend.ai.draft;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * AI가 준 JSON을 그대로 담은 것. 아직 믿으면 안 되는 값이라 enum이 아니라 String으로 받는다.
 * {@link ProjectDraftService}가 검사해서 {@link ProjectDraftResponse}로 바꾼다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RawDraft(List<String> fields, List<Role> roles, List<Skill> skills,
                       String deadline, String startDate, String endDate) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Role(String role, Integer capacity) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Skill(String name, Boolean required, Integer requiredLevel) {}

    public RawDraft {
        fields = fields == null ? List.of() : fields;
        roles = roles == null ? List.of() : roles;
        skills = skills == null ? List.of() : skills;
    }
}
