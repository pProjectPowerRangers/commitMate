package com.commitmate.backend.project.review.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 프로필의 협업 온도 (GET /api/users/{userId}/temperature, 상세 설계 4장 "프로필에 보여주는 것").
 *
 * @param temperature           0.0~99.0℃ (처음 36.5)
 * @param reviewCount           받은 평가 수
 * @param fewReviews            받은 평가가 3건 미만 → 화면에 "아직 협업 기록이 적어요" (신규 사용자를 나쁘게 보이지 않게)
 * @param completedProjectCount 끝까지 함께한(완료된) 프로젝트 수
 * @param topPraises            받은 칭찬 키워드 상위 3개와 횟수 (공개)
 * @param regrets               받은 아쉬움 키워드별 횟수. 본인 프로필일 때만 있고, 남의 프로필이면 null (비공개)
 */
public record TemperatureResponse(
        Long userId,
        BigDecimal temperature,
        int reviewCount,
        boolean fewReviews,
        long completedProjectCount,
        List<KeywordCount> topPraises,
        List<KeywordCount> regrets
) {
}
