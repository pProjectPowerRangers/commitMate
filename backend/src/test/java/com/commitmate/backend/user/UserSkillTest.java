package com.commitmate.backend.user;

import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserSkillTest {

    User user = new User("test@commitmate.com", "encoded-password", "현서");
    Skill java = new Skill("Java", SkillCategory.BACKEND);

    @Test
    void 레벨_1에서_4까지는_추가된다() {
        user.addSkill(java, 3);
        assertThat(user.getSkills()).hasSize(1);
        assertThat(user.getSkills().get(0).getLevel()).isEqualTo(3);
    }

    @Test
    void 레벨_0이나_5는_예외() {
        assertThatThrownBy(() -> user.addSkill(java, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> user.addSkill(java, 5)).isInstanceOf(IllegalArgumentException.class);
    }
}