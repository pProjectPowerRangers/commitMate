package com.commitmate.backend.ai.draft;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.skill.SkillCategory;

import java.util.List;

/** 검사를 통과한 초안. 등록 화면의 분야·모집 역할·요구 기술 칸에 그대로 채운다 (저장은 팀장이 등록을 눌러야 됨) */
public record ProjectDraftResponse(List<ProjectField> fields, List<Role> roles, List<Skill> skills) {

    public record Role(SkillCategory role, int capacity) {}

    public record Skill(Long skillId, String name, boolean required, int requiredLevel) {}
}
