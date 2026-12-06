package com.commitmate.backend.project;

/**
 * 프로젝트 상태 (상세 설계 5장).
 *
 * <p>RECRUITING → CLOSED → IN_PROGRESS → COMPLETED. 팀원이 나가면 CLOSED → RECRUITING으로 다시 열린다.
 * 상태를 바꾸는 메서드(마감·시작·완료)는 2주차 상태 변경 API에서 Project에 추가한다.
 */
public enum ProjectStatus {
    RECRUITING,   // 모집 중
    CLOSED,       // 모집 마감
    IN_PROGRESS,  // 진행 중
    COMPLETED     // 완료
}
