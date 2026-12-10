package com.commitmate.backend.application;

/**
 * 승인 동시성 처리 방식 (C-6). application.yml의 commitmate.approval.lock-mode로 고른다.
 *
 * <ul>
 *   <li>NONE: 추가 락 없음. 역할(ProjectRole)·지원서의 @Version만 있는 C-3 그대로.
 *       같은 역할 정원 초과는 막지만, 다른 역할 마지막 자리 동시 승인 때 "다 찼는데 모집 중" 버그가 남는다 (비교용 기준선)</li>
 *   <li>OPTIMISTIC: 승인할 때마다 그 프로젝트의 모든 역할 버전을 강제로 올린다 → 같은 프로젝트 승인끼리 충돌 → 늦은 쪽은 재시도</li>
 *   <li>PESSIMISTIC: 승인 시작 때 프로젝트 행을 SELECT ... FOR UPDATE로 잠근다 → 같은 프로젝트 승인은 한 줄로 서서 차례대로</li>
 * </ul>
 */
public enum ApprovalLockMode {
    NONE, OPTIMISTIC, PESSIMISTIC       // NONE(아무것도 안 함, 예전 그대로), OPTIMISTIC(낙관적 락), PESSIMISTIC(비관적 락)im0-k9o
}
