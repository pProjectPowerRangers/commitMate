package com.commitmate.backend.application.manage.assistant;

import java.util.List;

/**
 * 도우미의 답.
 *
 * @param answer       AI가 쓴 글 (지원자 이름은 서버가 되돌려 넣음)
 * @param steps        AI가 고른 도구로 무엇을 확인했는지, 순서대로
 * @param applicants   답에 나온 지원자. 숫자는 AI가 아니라 서버 계산값
 * @param combinations 비교한 조합 중 위 3개. 조합을 비교하지 않았으면 빈 목록
 */
public record AssistantAnswer(String answer, List<String> steps, List<Applicant> applicants, List<Combination> combinations) {

    /** contribution은 팀이 요구 기술을 다 채웠으면 null */
    public record Applicant(long applicationId, String nickname, String roleName, int matchScore, Integer contribution, int coverageAfter) {}

    public record Combination(List<String> nicknames, int coverageAfter) {}
}
