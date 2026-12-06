package com.commitmate.backend.common;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 프로젝트 분야이자 사용자 관심 분야 (상세 설계 1장, 기타 없음).
 *
 * <p>"무엇을 만드는 프로젝트인지" 기준. 프로젝트는 1~3개, 사용자는 여러 개 고른다.
 * DB에는 이름(WEB 등)으로 저장한다(@Enumerated(EnumType.STRING)).
 */
@Getter
@RequiredArgsConstructor
public enum ProjectField {
    WEB("웹 서비스"),
    MOBILE("모바일 앱"),
    AI("AI·머신러닝"),
    DATA("데이터 분석·시각화"),
    GAME("게임"),
    INFRA("클라우드·인프라"),
    IOT("IoT·임베디드");

    private final String displayName;
}
