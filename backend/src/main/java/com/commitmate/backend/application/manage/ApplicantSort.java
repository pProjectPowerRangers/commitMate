package com.commitmate.backend.application.manage;

import com.commitmate.backend.application.ApplyErrorCode;
import com.commitmate.backend.application.ApplyException;
import com.commitmate.backend.matching.ApplicantOrder;

import java.util.Comparator;
import java.util.Locale;

/**
 * 지원자 목록 정렬 3종 (applicants.md 1절, 계산 규칙 결정 6).
 *
 * <ul>
 *   <li>CONTRIBUTION: 기여도 desc → 매칭 desc → 지원일 asc. 기여도가 없으면(팀 100, PENDING 아님) 0으로 봐서 결국 MATCH와 같은 순서</li>
 *   <li>MATCH: 매칭 desc → 지원일 asc</li>
 *   <li>DATE: 지원일 asc (먼저 지원한 사람 위)</li>
 * </ul>
 */
enum ApplicantSort {
    CONTRIBUTION(ApplicantOrder.DEFAULT),
    MATCH(ApplicantOrder.MATCH),
    DATE(ApplicantOrder.DATE);

    private final Comparator<ApplicantOrder.Ranked> order;

    ApplicantSort(Comparator<ApplicantOrder.Ranked> order) {
        this.order = order;
    }

    Comparator<ApplicantOrder.Ranked> order() {
        return order;
    }

    /** 응답에 "실제 적용된 값"으로 내려줄 소문자 이름 (contribution·match·date) */
    String value() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * 쿼리 값 → enum. 대소문자는 안 가린다.
     * Spring이 enum으로 바로 바꾸게(@RequestParam ApplicantSort) 하면 틀린 값이 공통 400(COMMON_001)이 돼서,
     * 명세의 INVALID_SORT 코드로 주려고 직접 바꾼다.
     */
    static ApplicantSort from(String value) {
        if (value == null || value.isBlank()) return CONTRIBUTION;
        for (ApplicantSort s : values()) {
            if (s.value().equalsIgnoreCase(value.strip())) return s;
        }
        throw new ApplyException(ApplyErrorCode.INVALID_SORT);
    }
}
