package com.commitmate.backend.application.manage;

import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.Availability;
import com.commitmate.backend.matching.MatchingService;
import com.commitmate.backend.matching.SkillRequirement;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.user.CollabGoal;
import com.commitmate.backend.user.MeetingStyle;
import com.commitmate.backend.user.User;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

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
     * interests = 관심 분야 이름("WEB" 등). 매칭 계산기가 아직 문자열을 받아서(이슈 #3) enum 이름으로 바꿔 담는다.
     * 사용자 행이 없으면(시드·테스트 데이터) 이름 null, 기술 0개, 관심 분야 0개로 본다.
     */
    record Member(Long userId, String nickname, Map<Long, Integer> skills, Map<Long, String> skillNames,
                  Availability availability, Set<String> interests,   // interests = 지원자의 관심 분야("WEB" 등). 이게 있어야 매칭 점수의 관심 분야 20%가 0이 아니게 계산된다
                  Double temperature,     // 협업 온도(B-8). 카드·상세에 표시만 하고 점수엔 안 넣는다. 사용자 행이 없으면 null
                  Integer reviewCount,    // 받은 평가 수(아래 줄 설명 참고)
                  String githubUrl, String portfolioUrl,          // 작업 이력 링크 (사용자 테스트 반영). 표시만
                  CollabGoal collabGoal, MeetingStyle meetingStyle) {  // 협업 방식 (사용자 테스트 반영). 표시만, 점수엔 안 넣음
            // reviewCount: 받은 평가 수. 온도 옆에 "(평가 0건)"처럼 보여 줘서 기본값 36.5℃와 좋은 평가를 구분한다. 사용자 행이 없으면 null

        static Member of(Long userId, User user) {
            if (user == null) return new Member(userId, null, Map.of(), Map.of(), new Availability(null, Set.of()), Set.of(), null, null, null, null, null, null);  // 사용자가 없으면(시드·테스트) null 대신 빈 값으로 채운다 → 계산할 때 NPE 없이 기술·관심 분야 0개, 0점으로 처리
            Map<Long, Integer> skills = new HashMap<>();
            Map<Long, String> names = new HashMap<>();
            user.getSkills().forEach(us -> {        // skills·skill은 fetch join으로 이미 읽어 둠 → 추가 SELECT 없음
                skills.put(us.getSkill().getId(), us.getLevel());
                names.put(us.getSkill().getId(), us.getSkill().getName());
            });
            // interests는 fetch join에 넣지 않았다 → 처음 꺼낼 때 batch fetch(default_batch_fetch_size)로
            // 이번에 읽은 사용자들 것을 IN 쿼리 한 번에 가져온다 (ApplicantUserRepository 주석 참고)
            Set<String> interests = user.getInterests().stream().map(ProjectField::name).collect(Collectors.toUnmodifiableSet());   // 사용자의 관심 분야 꺼냄 >> 하나씩 흘려보낼 준비 >> enum을 이름 문자열로 바꿈 >> 다시 Set으로 모음.
            return new Member(userId, user.getName(), Map.copyOf(skills), Map.copyOf(names),
                    new Availability(user.getWeeklyHours(), user.getTimeSlots()), interests,
                    user.getTemperature().doubleValue(), user.getReviewCount(),
                    user.getGithubUrl(), user.getPortfolioUrl(), user.getCollabGoal(), user.getMeetingStyle());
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
