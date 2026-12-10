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

    @Test // JUnit이 실행할 테스트라는 표시
    void 같은_기술을_두_번_추가하면_예외() {
        user.addSkill(java, 3); // Java를 레벨 3으로 한 번 추가 (정상)

        assertThatThrownBy(() -> user.addSkill(java, 2)) // 같은 Java를 또 추가하면
                .isInstanceOf(UserException.class) // 우리가 만든 UserException이 나야 하고 (그래야 500이 아니라 400)
                .hasMessage("같은 기술을 두 번 등록할 수 없습니다."); // 사용자에게 보일 메시지도 맞아야 한다

        assertThat(user.getSkills()).hasSize(1); // 두 번째는 들어가지 않고 처음 1개만 남아 있어야 한다
    }
}