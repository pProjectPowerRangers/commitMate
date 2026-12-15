package com.commitmate.backend.user;

import java.math.BigDecimal;

/**
 * 회원의 협업 온도 현재 값 (B-8). 온도 화면을 만드는 쪽(project.review)에 User 엔티티 대신 넘기는 값.
 *
 * @param temperature 0.0~99.0, 소수 첫째 자리까지
 * @param reviewCount 받은 평가 수
 */
public record UserTemperature(Long userId, BigDecimal temperature, int reviewCount) {
}
