package com.commitmate.backend.ai.draft;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

/**
 * AI가 찾은 날짜 중 믿을 수 있는 것만 남긴다. 못 믿는 날짜는 null → 화면에서 팀장이 직접 고른다.
 *
 * <ul>
 *   <li>글에 그 월·일이 실제로 적혀 있어야 한다. AI가 지어낸 날짜를 막는다.
 *       "다음 주 금요일", "3월~6월"처럼 월·일이 없으면 채우지 않는다</li>
 *   <li>순서: 오늘 ≤ 마감일 ≤ 시작일 ≤ 종료일 (공고 등록 규칙과 같음). 어긋난 날짜는 버린다</li>
 * </ul>
 */
record DraftDates(LocalDate deadline, LocalDate startDate, LocalDate endDate) {

    static DraftDates of(RawDraft raw, String description, LocalDate today) {
        LocalDate deadline = pick(raw.deadline(), description, today);
        LocalDate start = pick(raw.startDate(), description, deadline != null ? deadline : today);
        LocalDate end = pick(raw.endDate(), description, start != null ? start : deadline != null ? deadline : today);
        return new DraftDates(deadline, start, end);
    }

    private static LocalDate pick(String value, String description, LocalDate earliest) {
        LocalDate date = parse(value);
        return date == null || date.isBefore(earliest) || !writtenIn(description, date) ? null : date;
    }

    private static LocalDate parse(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return LocalDate.parse(value.strip());   // yyyy-MM-dd
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** "1월 8일", "1/8", "01.08", "2027-01-08"처럼 적혀 있는지. 1월 18일을 1월 8일로 잘못 보지 않게 앞뒤 숫자를 막는다 */
    private static boolean writtenIn(String description, LocalDate date) {
        return Pattern.compile("(?<!\\d)0?%d\\s*(?:월|[./-])\\s*0?%d(?!\\d)".formatted(date.getMonthValue(), date.getDayOfMonth()))
                .matcher(description).find();
    }
}
