package com.commitmate.backend.ai.draft;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.skill.SkillCategory;

import java.time.LocalDate;
import java.util.List;

/** 검사를 통과한 초안. 등록 화면의 같은 칸에 그대로 채운다 (저장은 팀장이 등록을 눌러야 됨). 날짜는 글에 없으면 null */
public record ProjectDraftResponse(List<ProjectField> fields, List<Role> roles, List<Skill> skills,
                                   LocalDate deadline, LocalDate startDate, LocalDate endDate) {

    public record Role(SkillCategory role, int capacity) {}

    public record Skill(Long skillId, String name, boolean required, int requiredLevel) {}
}
