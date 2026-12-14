package com.commitmate.backend.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * @Async를 켠다 (D-9 알림). 이게 없으면 @Async를 붙여도 호출한 스레드에서 그대로 실행된다.
 *
 * <p>실행기는 스프링 부트 기본 스레드 풀(applicationTaskExecutor)을 쓴다.
 * 알림 저장이 느리거나 실패해도 승인 응답이 기다리거나 실패하지 않게 하려는 용도다.
 */
@Configuration
@EnableAsync
public class AsyncConfig {
}
