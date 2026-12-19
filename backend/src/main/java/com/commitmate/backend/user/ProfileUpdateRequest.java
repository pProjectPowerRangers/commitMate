package com.commitmate.backend.user;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.SkillCategory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Set;

/**
 * 프로필 수정 요청. 편집 화면의 값을 통째로 보낸다 (보내지 않은 칸은 비운 것으로 본다).
 * 검사에 걸리면 공통 핸들러가 400 COMMON_001 "칸이름: 메시지"로 응답한다.
 */
public record ProfileUpdateRequest(
        @Size(max = 50, message = "학과는 50자 이내로 입력해 주세요")
        String major,

        @Min(value = 1, message = "학년은 1~6 사이로 입력해 주세요")
        @Max(value = 6, message = "학년은 1~6 사이로 입력해 주세요")
        Integer grade,

        @Size(max = 200, message = "소개는 200자 이내로 입력해 주세요")
        String intro,

        @Size(max = 200, message = "GitHub 주소는 200자 이내로 입력해 주세요")
        String githubUrl,
        SkillCategory preferredRole,

        @NotNull(message = "주당 가능 시간을 입력해 주세요")
        @Min(value = 1, message = "주당 가능 시간은 1~40 사이로 입력해 주세요")
        @Max(value = 40, message = "주당 가능 시간은 1~40 사이로 입력해 주세요")
        Integer weeklyHours,

        @NotEmpty(message = "가능한 시간대를 1개 이상 골라 주세요")
        Set<TimeSlot> timeSlots,

        Set<ProjectField> interests,

        @NotNull(message = "보유 기술 목록을 보내 주세요")
        @Size(max = 20, message = "기술은 20개까지 등록할 수 있습니다")
        List<@Valid SkillLevel> skills,

        // 아래 세 칸은 12/19 사용자 테스트 반영. 모두 선택 입력이라 비워도 된다
        @Size(max = 200, message = "포트폴리오 주소는 200자 이내로 입력해 주세요")
        String portfolioUrl,
        CollabGoal collabGoal,      // 팀 프로젝트 목표
        MeetingStyle meetingStyle   // 선호 회의 방식
) {

    /** 기술 하나 + 레벨 */
    public record SkillLevel(
            @NotNull(message = "기술을 골라 주세요")
            Long skillId,

            @NotNull(message = "레벨을 골라 주세요")
            @Min(value = 1, message = "레벨은 1~4 사이로 골라 주세요")
            @Max(value = 4, message = "레벨은 1~4 사이로 골라 주세요")
            Integer level
    ) {
    }
}