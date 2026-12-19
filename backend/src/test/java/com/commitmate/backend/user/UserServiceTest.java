package com.commitmate.backend.user;

import com.commitmate.backend.common.JpaAuditingConfig;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import com.commitmate.backend.skill.SkillService;
import com.commitmate.backend.user.ProfileResponse.SkillItem;
import com.commitmate.backend.user.ProfileUpdateRequest.SkillLevel;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 프로필 저장·조회 테스트. @DataJpaTest는 H2를 띄우고, 테스트가 끝나면 전부 롤백한다.
 * 시드(SkillDataInitializer)는 여기서 안 돌아서 기술을 직접 넣는다.
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, UserService.class, SkillService.class})
class UserServiceTest {

    @Autowired EntityManager em;
    @Autowired UserService userService;

    Long userId;
    Skill java;
    Skill spring;
    Skill react;

    @BeforeEach
    void setUp() {
        java = new Skill("Java", SkillCategory.BACKEND);
        spring = new Skill("Spring Boot", SkillCategory.BACKEND);
        react = new Skill("React", SkillCategory.FRONTEND);
        em.persist(java);
        em.persist(spring);
        em.persist(react);

        User user = new User("profile@test.com", "encoded-password", "현서"); // 가입 직후 상태의 회원
        em.persist(user);
        userId = user.getId();

        flushAndClear();
    }

    @Test
    @DisplayName("프로필을 저장하면 다시 조회해도 그대로고, 완성 상태가 된다")
    void saveAndRead() {
        userService.updateProfile(userId, request(List.of(
                new SkillLevel(java.getId(), 3),
                new SkillLevel(spring.getId(), 2))));
        flushAndClear();

        ProfileResponse profile = userService.getProfile(userId);

        assertThat(profile.weeklyHours()).isEqualTo(10);
        assertThat(profile.timeSlots()).containsExactly(TimeSlot.WEEKEND);
        assertThat(profile.interests()).containsExactly(ProjectField.WEB);
        assertThat(profile.skills())
                .extracting(SkillItem::name, SkillItem::level)
                .containsExactlyInAnyOrder(tuple("Java", 3), tuple("Spring Boot", 2));
        assertThat(profile.profileComplete()).isTrue();
    }

    @Test
    @DisplayName("기술을 바꾸면 남은 건 레벨만 바뀌고, 빠진 건 지워지고, 새 건 추가된다 (유니크 제약 에러 없음)")
    void changeSkills() {
        userService.updateProfile(userId, request(List.of(
                new SkillLevel(java.getId(), 3),
                new SkillLevel(spring.getId(), 2))));
        flushAndClear();

        userService.updateProfile(userId, request(List.of(
                new SkillLevel(java.getId(), 4),
                new SkillLevel(react.getId(), 2))));
        flushAndClear();

        ProfileResponse profile = userService.getProfile(userId);
        assertThat(profile.skills())
                .extracting(SkillItem::name, SkillItem::level)
                .containsExactlyInAnyOrder(tuple("Java", 4), tuple("React", 2));
    }

    @Test
    @DisplayName("같은 기술을 두 번 보내면 400 USER_002")
    void duplicateSkill() {
        assertThatThrownBy(() -> userService.updateProfile(userId, request(List.of(
                new SkillLevel(java.getId(), 3),
                new SkillLevel(java.getId(), 2)))))
                .isInstanceOf(UserException.class)
                .extracting("errorCode").isEqualTo(UserErrorCode.DUPLICATE_SKILL);
    }

    @Test
    @DisplayName("없는 기술 번호를 보내면 400 USER_004")
    void unknownSkill() {
        assertThatThrownBy(() -> userService.updateProfile(userId, request(List.of(
                new SkillLevel(99999L, 3)))))
                .isInstanceOf(UserException.class)
                .extracting("errorCode").isEqualTo(UserErrorCode.SKILL_NOT_FOUND);
    }

    @Test
    @DisplayName("포트폴리오 주소·목표·회의 방식을 저장하면 다시 조회해도 그대로다 (사용자 테스트 반영)")
    void saveCollaboration() {
        ProfileUpdateRequest base = request(List.of(new SkillLevel(java.getId(), 3)));
        // record는 값을 못 바꿔서, 기본 요청을 복사하면서 마지막 세 칸만 채운 새 요청을 만든다
        ProfileUpdateRequest withCollab = new ProfileUpdateRequest(
                base.major(), base.grade(), base.intro(), base.githubUrl(),
                base.preferredRole(), base.weeklyHours(), base.timeSlots(), base.interests(), base.skills(),
                "https://notion.so/me", CollabGoal.PORTFOLIO, MeetingStyle.ONLINE);

        userService.updateProfile(userId, withCollab);
        flushAndClear();

        ProfileResponse profile = userService.getProfile(userId);
        assertThat(profile.portfolioUrl()).isEqualTo("https://notion.so/me");
        assertThat(profile.collabGoal()).isEqualTo(CollabGoal.PORTFOLIO);
        assertThat(profile.meetingStyle()).isEqualTo(MeetingStyle.ONLINE);
    }

    @Test
    @DisplayName("기술이 0개면 저장은 되지만 프로필 미완성이다")
    void noSkillsMeansIncomplete() {
        userService.updateProfile(userId, request(List.of()));
        flushAndClear();

        assertThat(userService.getProfile(userId).profileComplete()).isFalse();
    }


    private ProfileUpdateRequest request(List<SkillLevel> skills) {
        return new ProfileUpdateRequest(
                "컴퓨터공학과", 3, "백엔드 공부 중", null,
                SkillCategory.BACKEND, 10,
                Set.of(TimeSlot.WEEKEND), Set.of(ProjectField.WEB),
                skills, null, null, null);   // 포트폴리오·목표·회의 방식은 선택 입력
    }


    private void flushAndClear() {
        em.flush();
        em.clear();
    }
}