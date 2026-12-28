package com.cotato.recruit.global.config;

import com.cotato.recruit.api.auth.docs.AuthOpenApi;
import com.cotato.recruit.domain.auth.security.JwtCookies;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import java.util.Optional;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerConfig {

    @Bean
    public OpenAPI openAPI(@Value("${server.servlet.session.cookie.name}") String cookieName,
            Optional<JwtCookies> jwt) {
        var components = new Components();
        String guide;
        if (jwt.isPresent()) {
            components.addSecuritySchemes("bearerAuth", new SecurityScheme()
                    .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
                    .description("재발급 응답의 data.accessToken 값만 입력한다."));
            components.addSecuritySchemes("refreshCookie", new SecurityScheme()
                    .type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.COOKIE).name(jwt.get().refreshName())
                    .description("브라우저가 자동 전송하는 HttpOnly Refresh 쿠키. 직접 입력하지 않는다."));
            guide = """
                    [Google 로그인 시작](/oauth2/authorization/google?returnTo=/) 후 이 탭으로 돌아온다.
                    인증 그룹에서 GET /api/auth/csrf의 data.token을 X-CSRF-TOKEN으로 보내 POST /api/auth/refresh를 실행한다.
                    data.member로 내 정보를 확인한다. 회원과 관리자 API는 해당 그룹의 Authorize에서
                    bearerAuth에 data.accessToken만 입력한다. 권한 변경과 로그아웃에도 CSRF 헤더가 필요하다.
                    재발급은 동시에 한 번만 실행한다.
                    """;
        } else {
            components.addSecuritySchemes("sessionCookie", new SecurityScheme()
                    .type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.COOKIE).name(cookieName)
                    .description("Google 로그인 후 브라우저가 자동 전송하는 HttpOnly 세션 쿠키"));
            guide = """
                    [Google 로그인 시작](/oauth2/authorization/google?returnTo=/) 후 회원 그룹의 GET /api/auth/me로 확인한다.
                    권한 변경과 로그아웃은 로그인 후 새로 받은 CSRF 토큰을 요청 헤더에 넣어 호출한다.
                    """;
        }
        return new OpenAPI()
                // 프록시 뒤에서도 문서를 연 API 서버의 HTTPS 주소를 그대로 사용한다.
                .addServersItem(new Server().url("/").description("현재 API 서버"))
                .components(components)
                .info(new Info()
                        .title("COTATO Recruit API")
                        .description(guide + "\n다른 출처에서 쿠키를 주고받을 때는 `credentials: 'include'`를 지정한다.")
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
    public GroupedOpenApi memberApi(AuthOpenApi securityEndpoints) {
        return GroupedOpenApi.builder().group("members").displayName("회원")
                .pathsToMatch("/api/auth/me", "/api/members/**")
                .addOpenApiCustomizer(securityEndpoints::customiseMember)
                .build();
    }

    @Bean
    public GroupedOpenApi adminMemberApi(AuthOpenApi securityEndpoints) {
        return GroupedOpenApi.builder().group("admin-members").displayName("관리자 · 회원")
                .pathsToMatch("/api/admin/members", "/api/admin/members/**")
                .addOpenApiCustomizer(securityEndpoints::customiseMember)
                .build();
    }

    @Bean
    public GroupedOpenApi adminFaqApi() {
        return GroupedOpenApi.builder().group("admin-faqs").displayName("관리자 · FAQ")
                .pathsToMatch("/api/admin/faq-categories", "/api/admin/faq-categories/**")
                .addOpenApiCustomizer(api -> {
                    String scheme = api.getComponents().getSecuritySchemes().containsKey("bearerAuth")
                            ? "bearerAuth" : "sessionCookie";
                    api.getPaths().values().forEach(path -> path.readOperations().forEach(operation ->
                            operation.setSecurity(List.of(new SecurityRequirement().addList(scheme)))));
                })
                .build();
    }

    @Bean
    public GroupedOpenApi faqApi() {
        return GroupedOpenApi.builder().group("faqs").displayName("FAQ")
                .pathsToMatch("/api/faqs")
                .build();
    }
}
