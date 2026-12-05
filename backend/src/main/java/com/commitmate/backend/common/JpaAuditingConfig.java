package com.commitmate.backend.common;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * BaseEntity의 @CreatedDate를 켜는 설정.
 *
 * <p>BackendApplication에 직접 붙이지 않고 따로 둔 이유: @WebMvcTest 같은 슬라이스 테스트에서
 * JPA 없이 컨텍스트를 띄울 때 "JPA metamodel must not be empty" 에러가 나지 않게 하려고.
 * JPA 테스트(@DataJpaTest)에서는 @Import(JpaAuditingConfig.class)로 불러온다.
 */
@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {
}
