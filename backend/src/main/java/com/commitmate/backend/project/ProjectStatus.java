package com.commitmate.backend.project;

/**
 * 프로젝트 상태 (상세 설계 5장).
 *
 * <p>RECRUITING → CLOSED → IN_PROGRESS → COMPLETED. 팀원이 나가면 CLOSED → RECRUITING으로 다시 열린다.
 * 상태를 바꾸는 메서드는 Project.close()·start()·complete() (B-6). 순서를 건너뛰거나 되돌릴 수 없다.
 */
public enum ProjectStatus {
    RECRUITING,   // 모집 중
    CLOSED,       // 모집 마감
    IN_PROGRESS,  // 진행 중
    COMPLETED     // 완료
}
