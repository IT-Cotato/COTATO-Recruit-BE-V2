package com.cotato.recruit.global.config;

import com.cotato.recruit.domain.auth.AuthProperties;
import com.cotato.recruit.domain.auth.LoginRedirectPolicy;
import com.cotato.recruit.domain.auth.security.ApiSecurityHandler;
import com.cotato.recruit.domain.auth.security.GoogleAuthorizationRequestRepository;
import com.cotato.recruit.domain.auth.security.GoogleLoginHandler;
import com.cotato.recruit.domain.auth.security.GoogleLoginStartFilter;
import com.cotato.recruit.domain.auth.security.GoogleOidcUserService;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.web.cors.CorsConfigurationSource;

@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, CorsConfigurationSource corsConfigurationSource,
            ClientRegistrationRepository registrations, GoogleAuthorizationRequestRepository authorizationRequests,
            GoogleOidcUserService oidcUserService, GoogleLoginHandler loginHandler,
            OAuth2AuthorizedClientService authorizedClients, SecurityContextRepository contexts,
            LoginRedirectPolicy redirectPolicy, ApiSecurityHandler apiHandler) throws Exception {
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .csrf(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        .sessionFixation(fixation -> fixation.changeSessionId()))
                .securityContext(context -> context.securityContextRepository(contexts))
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .exceptionHandling(errors -> errors.authenticationEntryPoint(apiHandler).accessDeniedHandler(apiHandler))
                .oauth2Login(oauth -> oauth.loginPage("/oauth2/authorization/google")
                        .authorizedClientService(authorizedClients)
                        .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(resolver)
                                .authorizationRequestRepository(authorizationRequests))
                        .userInfoEndpoint(endpoint -> endpoint.oidcUserService(oidcUserService))
                        .successHandler(loginHandler).failureHandler(loginHandler))
                .logout(logout -> logout.logoutUrl("/api/auth/logout").logoutSuccessHandler(apiHandler))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/oauth2/authorization/google", "/login/oauth2/code/google",
                                "/api/auth/csrf", "/actuator/health", "/actuator/health/**",
                                "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/me").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/auth/logout").permitAll()
                        // 모집·관리자 API는 각 기능에서 인가 규칙을 추가하기 전까지 닫아 둔다.
                        .anyRequest().denyAll())
                .addFilterBefore(new GoogleLoginStartFilter(redirectPolicy, apiHandler),
                        OAuth2AuthorizationRequestRedirectFilter.class);
        return http.build();
    }
}
