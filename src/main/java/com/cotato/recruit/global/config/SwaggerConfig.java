package com.cotato.recruit.global.config;

import com.cotato.recruit.api.auth.docs.AuthOpenApi;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerConfig {

    @Bean
    public OpenAPI openAPI(@Value("${server.servlet.session.cookie.name}") String cookieName) {
        return new OpenAPI()
                // 프록시 뒤에서도 문서를 연 API 서버의 HTTPS 주소를 그대로 사용한다.
                .addServersItem(new Server().url("/").description("현재 API 서버"))
                .components(new Components().addSecuritySchemes("sessionCookie", new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.COOKIE).name(cookieName)
                        .description("Google 로그인 후 브라우저가 자동 전송하는 HttpOnly 세션 쿠키")))
                .info(new Info()
                        .title("COTATO Recruit API")
                        .description("""
                                상단에서 **인증** 또는 **회원**을 선택하세요.

                                [Google 로그인 시작](/oauth2/authorization/google?returnTo=/) → 회원의 `GET /api/auth/me`로 로그인 상태 확인.
                                다른 출처에서 API를 호출할 때는 `credentials: 'include'`를 지정하세요.
                                로그아웃은 로그인 후 새로 받은 CSRF 토큰을 요청 헤더에 넣어 호출합니다.
                                """)
                        .version("v1.0.0"));
    }

    @Bean
    public GroupedOpenApi authApi(AuthOpenApi securityEndpoints) {
        return GroupedOpenApi.builder().group("auth").displayName("인증")
                .pathsToMatch("/api/auth/**").pathsToExclude("/api/auth/me")
                .addOpenApiCustomizer(securityEndpoints)
                .build();
    }

    @Bean
    public GroupedOpenApi memberApi() {
        return GroupedOpenApi.builder().group("members").displayName("회원")
                .pathsToMatch("/api/auth/me", "/api/members/**")
                .build();
    }
}
