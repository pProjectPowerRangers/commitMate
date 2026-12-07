package com.commitmate.backend.global.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger 화면 오른쪽 위에 "Authorize" 버튼을 만든다.
 * 로그인 API로 받은 accessToken을 한 번 붙여 넣으면,
 * 이후 Swagger에서 보내는 모든 요청에 "Authorization: Bearer {토큰}" 헤더가 자동으로 붙는다.
 * → 팀원들이 출입증이 필요한 API를 Swagger로 테스트할 수 있다.
 */
@Configuration
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
@OpenAPIDefinition(security = @SecurityRequirement(name = "bearerAuth"))
public class OpenApiConfig {
}