package com.commitmate.backend.collab.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * 모임 추가. 요일은 firstDate에서 정해진다.
 *
 * @param firstDate 첫 모임 날짜 (이번 주 또는 다음 주)
 * @param weekly    true = 매주, false = firstDate 한 번만
 */
public record MeetingCreateRequest(
        @NotNull LocalDate firstDate,
        @NotNull Integer startHour,
        @NotNull Integer endHour,
        @NotNull Boolean weekly
) {
}
