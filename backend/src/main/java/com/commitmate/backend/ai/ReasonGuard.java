package com.commitmate.backend.ai;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * AI가 만든 문장을 화면에 내보내기 전에 검사한다. 하나라도 걸리면 버린다(빈 값).
 *
 * <ol>
 *   <li>비었거나 {@value #MAX_LENGTH}자(코드포인트)를 넘으면 버림</li>
 *   <li><b>숫자 금지</b>: 점수·순위는 계산 엔진만 정한다. AI가 "기여도 90"처럼 숫자를 바꿔 말할 틈을 아예 없앤다</li>
 *   <li><b>근거에 없는 영어 단어 금지</b>: 근거의 기술 이름을 지운 뒤에도 영어가 남으면 버림
 *       → 지원자가 갖지도 않은 "Kubernetes" 같은 기술을 지어내면 걸린다</li>
 * </ol>
 * 기술 이름 안의 숫자(예: "Vue3")는 2번 검사 전에 기술 이름째로 지워지므로 괜찮다.
 */
public final class ReasonGuard {

    static final int MAX_LENGTH = 200;

    /** 영어 글자 또는 숫자 (반각·전각 숫자 모두) */
    private static final Pattern LATIN_OR_DIGIT = Pattern.compile("[A-Za-z\\p{Nd}]");

    private ReasonGuard() {}

    public static Optional<String> check(String text, List<String> allowedSkillNames) {
        if (text == null) return Optional.empty();
        String trimmed = text.strip();
        if (trimmed.isEmpty()) return Optional.empty();
        if (trimmed.codePointCount(0, trimmed.length()) > MAX_LENGTH) return Optional.empty();

        // 긴 이름부터 지운다: "Spring Boot"를 먼저 지워야 "Spring"만 지우고 " Boot"가 남는 일이 없다
        String rest = trimmed.toLowerCase(Locale.ROOT);
        List<String> names = allowedSkillNames.stream()
                .map(n -> n.toLowerCase(Locale.ROOT))
                .sorted(Comparator.comparingInt(String::length).reversed())
                .toList();
        for (String name : names) {
            rest = rest.replace(name, " ");
        }

        if (LATIN_OR_DIGIT.matcher(rest).find()) return Optional.empty();
        return Optional.of(trimmed);
    }
}
