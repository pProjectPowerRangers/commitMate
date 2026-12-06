package com.commitmate.backend.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * 서비스 전체가 쓰는 "현재 시각"의 기준. 한국 서비스라서 서울 시간대로 고정한다.
 *
 * <p>LocalDate.now()는 서버(JVM)의 기본 시간대를 따른다. EC2·Docker는 보통 UTC라서
 * 한국 시간 00:00~09:00 사이에는 날짜가 하루 전으로 계산된다 (마감 다음 날 아침에도 지원이 통과됨).
 * 그래서 now()를 부를 때 이 Clock을 넘긴다: LocalDate.now(clock), LocalDateTime.now(clock)
 *
 * <p>테스트에서는 Clock.fixed(...)로 바꿔 끼우면 "오늘"을 고정할 수 있다.
 */
@Configuration
public class TimeConfig {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Bean
    public Clock clock() {
        return Clock.system(SEOUL);
    }
}
