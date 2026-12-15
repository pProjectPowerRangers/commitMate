package com.commitmate.backend.notification;

/**
 * 알림 종류 (D-9). 받는 사람은 기획(F10)대로 정해져 있다.
 *
 * <p>DB에는 이름(STRING)으로 저장한다. 화면은 이 값으로 아이콘·색을 고르고, 문장은 message를 그대로 보여준다.
 * 모집 완료 시 평가 요청 알림은 협업 온도(B) 이후 범위라 아직 넣지 않는다.
 */
public enum NotificationType {

    /** 새 지원 → 팀장에게 */
    NEW_APPLICATION,

    /** 지원 승인 → 지원자에게 */
    APPLICATION_APPROVED,

    /** 지원 거절 → 지원자에게 */
    APPLICATION_REJECTED
}
