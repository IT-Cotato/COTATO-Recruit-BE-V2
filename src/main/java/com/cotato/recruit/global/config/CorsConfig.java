package com.cotato.recruit.global.config;

import com.cotato.recruit.domain.auth.AuthProperties;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
    public CorsConfigurationSource corsConfigurationSource(AuthProperties properties) {
        CorsConfiguration config = new CorsConfiguration();
        // 로그인 복귀 주소는 환경마다 하나다. CORS는 팀의 운영·로컬 출처도 함께 허용한다.
        config.setAllowedOrigins(Stream.of(
                "https://recruit.cotato.kr",
                "http://localhost:3000",
                properties.frontendBaseUrl().toString().replaceFirst("/$", "")
        ).distinct().toList());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
