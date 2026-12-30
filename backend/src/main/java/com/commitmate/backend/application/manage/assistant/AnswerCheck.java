package com.commitmate.backend.application.manage.assistant;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * AI의 답을 화면에 내보내기 전에 하는 검사. 조회한 적 없는 지원자나 숫자가 있으면 지어낸 답으로 본다.
 *
 * <p>한계: 숫자가 결과에 있기만 하면 통과한다. "A1의 점수를 A2 점수로 바꿔 말한" 실수는 못 잡는다
 * → 화면이 답 아래에 지원자별 실제 숫자를 같이 보여 준다.
 */
final class AnswerCheck {

    private AnswerCheck() {}

    static final int MAX_LENGTH = 500;
    static final Pattern ALIAS = Pattern.compile("(?<![A-Za-z0-9])A(\\d+)(?![A-Za-z0-9])");
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    /**
     * @param evidence       질문과 도구 결과를 이어 붙인 글
     * @param candidateCount 지원자 수. 질문에 "A99"라고 적어도 없는 지원자는 통과시키지 않는다
     * @return 문제가 있으면 AI에게 알려 줄 이유, 없으면 빈 값
     */
    static Optional<String> problem(String answer, String evidence, int candidateCount) {
        if (answer == null || answer.isBlank()) return Optional.of("답이 비어 있어");
        if (answer.length() > MAX_LENGTH) return Optional.of("답이 너무 길어. 3문장 이내로 줄여");

        Set<String> knownAliases = found(ALIAS, evidence);
        for (String alias : found(ALIAS, answer)) {
            if (!knownAliases.contains(alias) || !exists(alias, candidateCount)) return Optional.of(alias + "는 조회 결과에 없는 지원자야");
        }
        Set<String> knownNumbers = found(NUMBER, evidence);
        for (String number : found(NUMBER, ALIAS.matcher(answer).replaceAll(""))) {
            // 한 자리 숫자는 "2명", "3순위"처럼 세는 말이 많아 넘어간다
            if (number.length() > 1 && !knownNumbers.contains(number)) return Optional.of(number + "는 조회 결과에 없는 숫자야");
        }
        return Optional.empty();
    }

    /** A1 ~ A(지원자 수)인지. A0, A01, 너무 큰 번호는 아니다 */
    private static boolean exists(String alias, int candidateCount) {
        return IntStream.rangeClosed(1, candidateCount).anyMatch(i -> alias.equals("A" + i));
    }

    private static Set<String> found(Pattern pattern, String text) {
        Set<String> values = new HashSet<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) values.add(matcher.group());
        return values;
    }
}
