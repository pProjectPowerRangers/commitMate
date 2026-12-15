package com.commitmate.backend.ai;

import java.util.Optional;

/**
 * 계산 근거 → 사람이 읽는 추천 이유 2문장.
 *
 * <p>약속: 실패·지연·검사 탈락이면 예외를 던지지 않고 {@code Optional.empty()}.
 * 화면은 그때 규칙 기반 이유 목록(reasons)만 보여 준다 → AI가 죽어도 지원자 화면은 그대로 동작.
 */
public interface ReasonNarrator {

    Optional<String> narrate(ReasonEvidence evidence);
}
