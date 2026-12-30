package com.commitmate.backend.ai.draft;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class DraftDatesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 30);

    private static DraftDates dates(String description, String deadline, String start, String end) {
        return DraftDates.of(new RawDraft(null, null, null, deadline, start, end), description, TODAY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"마감 1월 8일", "마감 1/8", "마감 01.08", "마감 2027-01-08", "마감 2027. 1. 8."})
    @DisplayName("글에 월·일이 적혀 있으면 채운다")
    void written(String description) {
        assertThat(dates(description, "2027-01-08", "", null).deadline()).isEqualTo("2027-01-08");
    }

    @ParameterizedTest
    @ValueSource(strings = {"마감은 다음 주 금요일", "마감 1월 18일", "마감 11월 8일", "마감 1월 중", "날짜 없음"})
    @DisplayName("글에 없는 날짜는 AI가 줘도 버린다")
    void notWritten(String description) {
        assertThat(dates(description, "2027-01-08", null, null).deadline()).isNull();
    }

    @Test
    @DisplayName("지난 날짜와 순서가 어긋난 날짜만 버리고 나머지는 살린다")
    void order() {
        assertThat(dates("12월 1일 마감, 1/11 시작, 2/26 끝", "2026-12-01", "2027-01-11", "2027-02-26"))
                .isEqualTo(new DraftDates(null, LocalDate.of(2027, 1, 11), LocalDate.of(2027, 2, 26)));
        assertThat(dates("1/8 마감, 1/5 시작, 2/26 끝", "2027-01-08", "2027-01-05", "2027-02-26"))
                .isEqualTo(new DraftDates(LocalDate.of(2027, 1, 8), null, LocalDate.of(2027, 2, 26)));
    }

    @Test
    @DisplayName("날짜 형식이 아니면 예외 없이 비워 둔다")
    void broken() {
        assertThat(dates("1월 8일", "1월 8일", "2027-02-30", "null")).isEqualTo(new DraftDates(null, null, null));
    }
}
