package com.cotato.recruit.domain.auth;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.auth")
public record AuthProperties(URI frontendBaseUrl, URI localFrontendBaseUrl, Duration authorizationRequestTimeout) {

    private static final String LOCAL_FRONTEND_ORIGIN = "https://local-recruit.cotato.kr:3000";

    public AuthProperties {
        if (frontendBaseUrl == null || frontendBaseUrl.getHost() == null
                || !("https".equals(frontendBaseUrl.getScheme()) || "http".equals(frontendBaseUrl.getScheme()))
                || frontendBaseUrl.getRawUserInfo() != null || frontendBaseUrl.getRawQuery() != null
                || frontendBaseUrl.getRawFragment() != null
                || !(frontendBaseUrl.getPath().isEmpty() || "/".equals(frontendBaseUrl.getPath()))) {
            throw new IllegalArgumentException("frontend-base-url must be an HTTP(S) origin");
        }
        if (localFrontendBaseUrl != null && !LOCAL_FRONTEND_ORIGIN.equals(localFrontendBaseUrl.toString())) {
            throw new IllegalArgumentException("local-frontend-base-url must be " + LOCAL_FRONTEND_ORIGIN);
        }
        if (authorizationRequestTimeout == null || authorizationRequestTimeout.isNegative()
                || authorizationRequestTimeout.isZero()) {
            throw new IllegalArgumentException("authorization-request-timeout must be positive");
        }
    }
}
