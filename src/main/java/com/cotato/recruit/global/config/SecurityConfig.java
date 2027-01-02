package com.cotato.recruit.global.config;

import com.cotato.recruit.domain.auth.AuthProperties;
import com.cotato.recruit.domain.auth.LoginRedirectPolicy;
import com.cotato.recruit.domain.auth.security.AccessTokenAuthenticationFilter;
import com.cotato.recruit.domain.auth.security.ApiSecurityHandler;
import com.cotato.recruit.domain.auth.security.GoogleAuthorizationRequestRepository;
import com.cotato.recruit.domain.auth.security.GoogleLoginHandler;
import com.cotato.recruit.domain.auth.security.GoogleLoginStartFilter;
import com.cotato.recruit.domain.auth.security.GoogleOidcUserService;
import com.cotato.recruit.domain.auth.security.JwtCookies;
import com.cotato.recruit.domain.auth.security.JwtLoginCompletion;
import com.cotato.recruit.domain.auth.token.TokenService;
import jakarta.servlet.DispatcherType;
import java.util.Optional;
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
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.security.web.session.SessionManagementFilter;
import org.springframework.web.cors.CorsConfigurationSource;

@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {

    @Bean
    public LoginRedirectPolicy loginRedirectPolicy(AuthProperties properties, Optional<JwtCookies> cookies) {
        return new LoginRedirectPolicy(properties, cookies.isPresent());
    }

    @Bean
    public SecurityContextRepository securityContextRepository(Optional<TokenService> tokens) {
        return tokens.isPresent() ? new NullSecurityContextRepository() : new HttpSessionSecurityContextRepository();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, CorsConfigurationSource corsConfigurationSource,
            ClientRegistrationRepository registrations, GoogleAuthorizationRequestRepository authorizationRequests,
            GoogleOidcUserService oidcUserService, GoogleLoginHandler loginHandler,
            OAuth2AuthorizedClientService authorizedClients, SecurityContextRepository contexts,
            LoginRedirectPolicy redirectPolicy, ApiSecurityHandler apiHandler,
            Optional<TokenService> tokens, Optional<JwtCookies> cookies) throws Exception {
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        if (tokens.isPresent()) {
            // OAuth 요청 저장소만 임시 세션을 사용한다. API 인증은 매 요청마다 Bearer로 수행한다.
            http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                            // ID 변경 후 응답 커밋 전에 삭제하면 기존 JDBC 행이 남는다. 원래 ID로 바로 폐기한다.
                            .sessionAuthenticationStrategy((auth, request, response) ->
                                    JwtLoginCompletion.invalidateTemporarySession(request)))
                    .csrf(csrf -> csrf.csrfTokenRepository(cookies.orElseThrow().csrfRepository()))
                    .logout(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.POST, "/api/auth/refresh").permitAll())
                    // Bearer 요청을 새 로그인으로 오인해 매번 CSRF 쿠키를 지우지 않도록 세션 처리 후 인증한다.
                    .addFilterAfter(new AccessTokenAuthenticationFilter(tokens.get(), apiHandler),
                            SessionManagementFilter.class);
        } else {
            http.csrf(Customizer.withDefaults())
                    .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                            .sessionFixation(fixation -> fixation.changeSessionId()))
                    .logout(logout -> logout.logoutUrl("/api/auth/logout").logoutSuccessHandler(apiHandler));
        }
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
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
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/oauth2/authorization/google", "/login/oauth2/code/google",
                                "/api/auth/csrf", "/actuator/health", "/actuator/health/**",
                                "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        // JWT와 세션 모두 회원 서비스에서 현재 운영진 권한을 검사한다. 변경 요청에는 CSRF도 필요하다.
                        .requestMatchers(HttpMethod.GET, "/api/auth/me", "/api/admin/members",
                                "/api/admin/members/role-histories").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/api/admin/members/{memberId}/role").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/admin/recruitments",
                                "/api/admin/recruitments/{recruitmentId}").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/admin/recruitments",
                                "/api/admin/recruitments/{recruitmentId}/close",
                                "/api/admin/recruitments/{recruitmentId}/reopen").authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/admin/recruitments/{recruitmentId}").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/admin/recruitments/{recruitmentId}").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/admin/mail-templates",
                                "/api/admin/mail-templates/{templateId}").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/admin/mail-templates",
                                "/api/admin/mail-templates/{templateId}/duplicate",
                                "/api/admin/mails/recipients/preview").authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/admin/mail-templates/{templateId}").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/admin/mail-templates/{templateId}").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/auth/logout").permitAll()
                        // 모집·관리자 API는 각 기능에서 인가 규칙을 추가하기 전까지 닫아 둔다.
                        .anyRequest().denyAll())
                .addFilterBefore(new GoogleLoginStartFilter(redirectPolicy, apiHandler),
                        OAuth2AuthorizationRequestRedirectFilter.class);
        return http.build();
    }
}
