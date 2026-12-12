package com.commitmate.backend.ai;

import java.util.Optional;

/**
 * AI를 끈 상태(commitmate.ai.reason.enabled=false, 기본값)에서 쓰는 구현. 항상 빈 값.
 * 로컬·테스트·CI는 AWS 자격 증명이 없으니 이게 기본이다.
 */
public class NoopReasonNarrator implements ReasonNarrator {

    @Override
    public Optional<String> narrate(ReasonEvidence evidence) {
        return Optional.empty();
    }
}
