package com.commitmate.backend.user;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.SkillCategory;

import java.util.List;

public record ProfileResponse(
        Long userId,
        String name,
        String major,
        Integer grade,
        String intro,
        String githubUrl,
        String portfolioUrl,        // 포트폴리오 주소 (12/19 사용자 테스트 반영)
        CollabGoal collabGoal,      // 팀 프로젝트 목표
        MeetingStyle meetingStyle,  // 선호 회의 방식
        SkillCategory preferredRole,
        Integer weeklyHours,
        List<TimeSlot> timeSlots,
        List<ProjectField> interests,
        List<SkillItem> skills,
        boolean profileComplete //프로필 완성 여부 (false면 프론트가 편집 화면으로 보낸다)
) {
    public record SkillItem(
            Long skillId,
            String name,
            SkillCategory category,
            int level
    ) {
    }

    public static ProfileResponse from(User user) {
        List<SkillItem> skills = user.getSkills().stream()
                .map(us -> new SkillItem(
                        us.getSkill().getId(),
                        us.getSkill().getName(),
                        us.getSkill().getCategory(),
                        us.getLevel()))
                .toList();

        return new ProfileResponse(
                user.getId(),
                user.getName(),
                user.getMajor(),
                user.getGrade(),
                user.getIntro(),
                user.getGithubUrl(),
                user.getPortfolioUrl(),
                user.getCollabGoal(),
                user.getMeetingStyle(),
                user.getPreferredRole(),
                user.getWeeklyHours(),
                user.getTimeSlots().stream().sorted().toList(),
                user.getInterests().stream().sorted().toList(),
                skills,
                user.isProfileComplete());
    }
}
