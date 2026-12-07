package com.commitmate.backend.application.manage;

import com.commitmate.backend.matching.Availability;
import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.SkillRequirement;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.user.User;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 지원자 목록·상세·밸런스가 공통으로 쓰는 "지금 프로젝트와 팀" 한 장 (C-4).
 * {@link ProjectSnapshotLoader}가 DB에서 한 번에 읽어서 만든다. 계산은 matching 패키지(C-1)가 한다.
 *
 * @param project      프로젝트 (역할·요구 기술 포함)
 * @param requirements 요구 기술 → 계산기 입력 모양
 * @param criteria     매칭 점수용 프로젝트 조건 (요구 기술, 가능 시간, 분야)
 * @param members      승인된 팀원(팀장 포함). 밸런스의 coveredBy와 커버리지 계산에 쓴다
 * @param skillNames   기술 id → 이름 (요구 기술 + 팀원·지원자 보유 기술)
 */
record ProjectSnapshot(Project project,
                       List<SkillRequirement> requirements,
                       MatchingService.ProjectCriteria criteria,
                       List<Member> members,
                       Map<Long, String> skillNames) {

    /**
     * 팀원 한 명 (또는 지원자 한 명). skills = 기술 id → 레벨(1~4), skillNames = 그 기술들의 이름.
     * 사용자 행이 없으면(시드·테스트 데이터) 이름 null, 기술 0개로 본다.
     */
    record Member(Long userId, String nickname, Map<Long, Integer> skills, Map<Long, String> skillNames,
                  Availability availability) {

        static Member of(Long userId, User user) {
            if (user == null) return new Member(userId, null, Map.of(), Map.of(), new Availability(null, Set.of()));
            Map<Long, Integer> skills = new HashMap<>();
            Map<Long, String> names = new HashMap<>();
            user.getSkills().forEach(us -> {        // skills·skill은 fetch join으로 이미 읽어 둠 → 추가 SELECT 없음
                skills.put(us.getSkill().getId(), us.getLevel());
                names.put(us.getSkill().getId(), us.getSkill().getName());
            });
            return new Member(userId, user.getName(), Map.copyOf(skills), Map.copyOf(names),
                    new Availability(user.getWeeklyHours(), user.getTimeSlots()));
        }
    }

    /** 커버리지 계산기에 넘기는 모양: 팀원마다 기술 맵 하나 */
    List<Map<Long, Integer>> memberSkills() {
        return members.stream().map(Member::skills).toList();
    }

    String nameOf(Long skillId) {
        return skillNames.getOrDefault(skillId, "#" + skillId);
    }
}
