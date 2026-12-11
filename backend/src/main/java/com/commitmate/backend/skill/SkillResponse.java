package com.commitmate.backend.skill;

public record SkillResponse(
        Long id,
        String name,
        SkillCategory category
){
    public static SkillResponse from(Skill skill){
        return new SkillResponse(skill.getId(), skill.getName(), skill.getCategory());
    }
}
