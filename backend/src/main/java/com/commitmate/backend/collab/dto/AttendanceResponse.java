package com.commitmate.backend.collab.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 이번 주(월~일, 서울 기준) 출석. 화면은 weekStart부터 7일을 그린다.
 * records는 체크인 시각 순.
 */
public record AttendanceResponse(LocalDate weekStart, LocalDate today, List<Record> records) {

    public record Record(Long userId, LocalDate date, OffsetDateTime checkedAt) {
    }
}
