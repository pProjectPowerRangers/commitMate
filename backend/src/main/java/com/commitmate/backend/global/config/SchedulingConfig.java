package com.commitmate.backend.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * @Scheduled 작업을 켠다 (B-6 자동 마감). 이게 없으면 @Scheduled를 붙여도 아무 일도 안 일어난다.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
