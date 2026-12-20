package com.commitmate.backend.user;

/**
 * 팀 프로젝트에서 바라는 목표 (협업 방식, 12/19 사용자 테스트 반영).
 * "학점이 목표인 사람"과 "수상이 목표인 사람"이 한 팀이면 속도·열정 차이로 팀이 흔들린다는 의견이 나와서,
 * 팀장이 지원자를 고를 때 볼 수 있게 프로필에 둔다. 매칭 점수에는 넣지 않는다.
 */
public enum CollabGoal {
    COMPLETE,   // 수업 학점·완주
    PORTFOLIO,  // 포트폴리오·고도화
    AWARD       // 공모전·해커톤 수상
}
