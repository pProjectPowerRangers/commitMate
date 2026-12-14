package com.commitmate.backend.collab.dto;

import jakarta.validation.constraints.NotNull;

/** 팀장이 고른 모임 시간. dayOfWeek 월=0 ~ 일=6, [startHour, endHour) */
public record MeetingTimeRequest(
        @NotNull Integer dayOfWeek,
        @NotNull Integer startHour,
        @NotNull Integer endHour
) {
}
