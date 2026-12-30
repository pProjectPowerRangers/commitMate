package com.commitmate.backend.ai.draft;

import java.util.regex.Pattern;

/**
 * 외부 AI로 보내기 전에 전화번호·이메일·링크를 지운다. 붙여넣은 모집 글에는 연락처가 섞여 있기 쉽다.
 *
 * <p>한계: 이름이나 "카톡 아이디 abc" 같은 글은 형식이 없어 못 거른다 → 화면에서 빼 달라고 안내한다.
 * AI에 보낼 글만 바꾸고, 팀장이 쓴 소개 글은 그대로 둔다.
 */
public final class ContactMasker {

    private ContactMasker() {}

    private static final Pattern URL = Pattern.compile("(?:https?://|www\\.|open\\.kakao\\.com/)[^\\s<>\"]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+");
    // 010-1234-5678, 01012345678, +82 10-1234-5678 / 02-123-4567, 031)123-4567
    private static final Pattern PHONE = Pattern.compile(
            "(?<!\\d)(?:(?:\\+?82[-.\\s]?0?|0)1[016789][-.\\s]?\\d{3,4}[-.\\s]?\\d{4}|0\\d{1,2}[-.)\\s]\\s?\\d{3,4}[-.\\s]\\d{4})(?!\\d)");

    public static String mask(String text) {
        String masked = URL.matcher(text).replaceAll("[링크]");
        masked = EMAIL.matcher(masked).replaceAll("[이메일]");
        return PHONE.matcher(masked).replaceAll("[전화번호]");
    }
}
