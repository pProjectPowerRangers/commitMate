package com.commitmate.backend.collab.dto;

import com.commitmate.backend.skill.SkillCategory;

/** 협업 공간 팀원 한 명. 이름을 찾지 못하면 "알 수 없음" */
public record MemberResponse(Long userId, String name, SkillCategory role, boolean leader) {
}
