package com.commitmate.backend.user;

/**
 * 선호하는 회의 방식 (협업 방식, 12/19 사용자 테스트 반영). 매칭 점수에는 넣지 않고 표시만 한다.
 */
public enum MeetingStyle {
    OFFLINE,  // 대면
    ONLINE,   // 비대면
    HYBRID    // 둘 다 괜찮음
}
