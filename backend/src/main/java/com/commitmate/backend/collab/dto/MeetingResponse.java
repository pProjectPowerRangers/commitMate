package com.commitmate.backend.collab.dto;

import java.util.List;

/**
 * 팀장이 고른 모임 시간과, 지금 가능 시간 기준으로 그 시간이 모두 되는 팀원 번호.
 * 가능 시간이 바뀌면 attendeeIds도 바뀐다 (조회 때 계산).
 */
public record MeetingResponse(int dayOfWeek, int startHour, int endHour, List<Long> attendeeIds) {
}
