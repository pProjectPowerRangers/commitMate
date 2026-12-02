package com.commitmate.backend.application;

/**
 * 지원서 상태.
 *
 * <pre>
 * PENDING ──취소──▶ CANCELED ──재지원──▶ PENDING
 * PENDING ──승인──▶ APPROVED
 * PENDING ──거절──▶ REJECTED
 * 그 외 전이는 전부 InvalidApplicationStateException (API에서 409)
 * </pre>
 *
 * <p>참고: ERD 초안 결정 2 "지원서 상태 전이" 표
 */
public enum ApplicationStatus {     // enum은 정해진 값만 쓸 수 있는 타입
    PENDING,   // 검토 중 (팀장이 아직 결정 안 함)
    APPROVED,  // 승인 → 팀원이 됨 (C-3에서 TeamMember 생성)
    REJECTED,  // 거절 → 같은 프로젝트에 재지원 불가
    CANCELED   // 지원자가 취소 → 재지원 가능 (같은 행을 PENDING으로 되돌림)
}
