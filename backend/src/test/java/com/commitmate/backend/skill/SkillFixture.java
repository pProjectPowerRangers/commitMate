package com.commitmate.backend.skill;

import org.springframework.test.util.ReflectionTestUtils;

/**
 * DB 없이 도는 단위 테스트용 Skill.
 * Skill에는 id를 넣는 생성자·setter가 없어서 리플렉션으로 넣는다. DB를 쓰는 테스트는 em.persist로 진짜 저장할 것.
 */
public final class SkillFixture {

    private SkillFixture() {
    }

    /** 번호가 붙은 기술. 이름은 "skill-번호", 분류는 BACKEND */
    public static Skill withId(long id) {
        Skill skill = new Skill("skill-" + id, SkillCategory.BACKEND);
        ReflectionTestUtils.setField(skill, "id", id);
        return skill;
    }
}
