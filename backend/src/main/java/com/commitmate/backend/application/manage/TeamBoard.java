package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.manage.dto.BalanceResponse;
import com.commitmate.backend.matching.SkillRequirement;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.SkillCategory;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 팀장 도우미가 질문 하나에 답하는 동안 쓰는 "지금 우리 팀과 검토 중 지원자" 한 장.
 * 처음에 한 번만 읽어 둔다 → AI를 여러 번 부르는 동안 DB 연결을 잡지 않고, 도중에 숫자가 바뀌지도 않는다.
 *
 * @param balance      팀 밸런스 화면과 같은 값
 * @param requirements 요구 기술 (커버리지 계산 입력)
 * @param memberSkills 승인된 팀원(팀장 포함)의 기술 맵
 * @param memberNames  팀원 이름. 질문에 이름이 있으면 가리는 데만 쓴다
 * @param candidates   검토 중(PENDING) 지원자. 지원자 탭의 기본 정렬(기여도순)과 같은 순서
 */
public record TeamBoard(BalanceResponse balance,
                        List<SkillRequirement> requirements,
                        List<Map<Long, Integer>> memberSkills,
                        List<String> memberNames,
                        List<Candidate> candidates) {

    /**
     * @param remaining       지원한 역할의 남은 자리. 0이면 지금은 승인할 수 없다
     * @param contribution    기여도. 팀이 이미 요구 기술을 다 채웠으면 null
     * @param coverageAfter   이 사람만 합류했을 때 팀 커버리지
     * @param fills           팀에 부족한 요구 기술 중 이 사람이 끌어올리는 것
     * @param requiredMissing 필수 기술 중 이 사람의 레벨이 모자란 것
     */
    public record Candidate(long applicationId, String nickname, SkillCategory role, int remaining,
                            Map<Long, Integer> skills, int matchScore, Integer contribution, int coverageAfter,
                            Integer weeklyHours, Set<TimeSlot> timeSlots,
                            List<String> fills, List<String> requiredMissing) {}
}
