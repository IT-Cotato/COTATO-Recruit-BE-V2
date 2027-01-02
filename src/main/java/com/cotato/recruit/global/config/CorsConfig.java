package com.cotato.recruit.global.config;

import com.cotato.recruit.domain.auth.AuthProperties;
import com.cotato.recruit.domain.auth.security.JwtCookies;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * 브라우저의 다른 출처 요청 중 허용할 출처·메서드를 정한다.
 * {@link SecurityConfig} 의 CORS 필터가 이 설정을 가져다 쓰며, 인증·인가 규칙은 여기서 다루지 않는다.
 */
@Configuration
public class CorsConfig {

    @Bean
    public CorsConfigurationSource corsConfigurationSource(AuthProperties properties, Optional<JwtCookies> cookies) {
        String frontend = properties.frontendBaseUrl().toString().replaceFirst("/$", "");
        var origins = cookies.isPresent() ? List.of(frontend)
                : Stream.of("https://recruit.cotato.kr", "http://localhost:3000", frontend).distinct().toList();
        var defaults = policy(origins, List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"), List.of("*"));
        if (cookies.isEmpty() || properties.localFrontendBaseUrl() == null) {
            return request -> defaults;
        }

        // 로컬 출처의 권한만 경로별로 좁힌다. 기존 프론트의 허용 메서드와 헤더는 그대로 둔다.
        String local = properties.localFrontendBaseUrl().toString();
        var routes = new UrlBasedCorsConfigurationSource();
        routes.registerCorsConfiguration("/api/auth/csrf",
                policy(List.of(local), List.of("GET"), List.of(HttpHeaders.CONTENT_TYPE)));
        var bearerGet = policy(List.of(local), List.of("GET"),
                List.of(HttpHeaders.CONTENT_TYPE, HttpHeaders.AUTHORIZATION));
        routes.registerCorsConfiguration("/api/auth/me", bearerGet);
        routes.registerCorsConfiguration("/api/admin/members", bearerGet);
        routes.registerCorsConfiguration("/api/admin/members/role-histories", bearerGet);
        routes.registerCorsConfiguration("/api/admin/members/{memberId}/role",
                policy(List.of(local), List.of("PATCH"),
                        List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, "X-CSRF-TOKEN")));
        routes.registerCorsConfiguration("/api/admin/recruitments",
                policy(List.of(local), List.of("GET", "POST"),
                        List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, "X-CSRF-TOKEN")));
        routes.registerCorsConfiguration("/api/admin/recruitments/{recruitmentId}",
                policy(List.of(local), List.of("GET", "PUT", "DELETE"),
                        List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, "X-CSRF-TOKEN")));
        var bearerPost = policy(List.of(local), List.of("POST"),
                List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, "X-CSRF-TOKEN"));
        routes.registerCorsConfiguration("/api/admin/recruitments/{recruitmentId}/close", bearerPost);
        routes.registerCorsConfiguration("/api/admin/recruitments/{recruitmentId}/reopen", bearerPost);
        var adminHeaders = List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, "X-CSRF-TOKEN");
        routes.registerCorsConfiguration("/api/admin/mail-templates",
                policy(List.of(local), List.of("GET", "POST"), adminHeaders));
        routes.registerCorsConfiguration("/api/admin/mail-templates/{templateId}",
                policy(List.of(local), List.of("GET", "PUT", "DELETE"), adminHeaders));
        routes.registerCorsConfiguration("/api/admin/mail-templates/{templateId}/duplicate", bearerPost);
        routes.registerCorsConfiguration("/api/admin/mails/recipients/preview", bearerPost);
        var csrfPost = policy(List.of(local), List.of("POST"), List.of(HttpHeaders.CONTENT_TYPE, "X-CSRF-TOKEN"));
        routes.registerCorsConfiguration("/api/auth/refresh", csrfPost);
        routes.registerCorsConfiguration("/api/auth/logout", csrfPost);
        // 매핑되지 않은 실제 요청도 CORS 필터에서 거부하도록 빈 정책을 반환한다.
        routes.registerCorsConfiguration("/**", new CorsConfiguration());
        return request -> local.equals(request.getHeader(HttpHeaders.ORIGIN))
                ? routes.getCorsConfiguration(request) : defaults;
    }

    private CorsConfiguration policy(List<String> origins, List<String> methods, List<String> headers) {
        var config = new CorsConfiguration();
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(methods);
        config.setAllowedHeaders(headers);
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);
        return config;
    }
}
