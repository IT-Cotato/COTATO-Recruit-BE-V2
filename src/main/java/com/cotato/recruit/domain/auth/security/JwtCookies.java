package com.cotato.recruit.domain.auth.security;

import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

@Component
@Profile("jwt & redis")
public final class JwtCookies {

    private final Clock clock;
    private final boolean secure;
    private final String refreshName;
    private final CookieCsrfTokenRepository csrf = new CookieCsrfTokenRepository();

    public JwtCookies(Clock clock, @Value("${server.servlet.session.cookie.secure:false}") boolean secure) {
        this.clock = clock;
        this.secure = secure;
        String prefix = secure ? "__Host-" : "";
        this.refreshName = prefix + "RECRUIT_REFRESH";
        csrf.setCookieName(prefix + "RECRUIT_CSRF");
        csrf.setHeaderName("X-CSRF-TOKEN");
        csrf.setCookieCustomizer(this::configure);
    }

    public String refreshName() {
        return refreshName;
    }

    public CsrfTokenRepository csrfRepository() {
        return csrf;
    }

    public String readRefresh(HttpServletRequest request) {
        String raw = null;
        if (request.getCookies() != null) {
            for (var cookie : request.getCookies()) {
                if (!refreshName.equals(cookie.getName())) continue;
                if (raw != null) throw new RecruitException(ErrorCode.AUTH_REFRESH_INVALID);
                raw = cookie.getValue();
            }
        }
        if (raw == null || raw.isBlank()) throw new RecruitException(ErrorCode.AUTH_REFRESH_INVALID);
        return raw;
    }

    public void writeRefresh(HttpServletResponse response, Jwt refresh) {
        long remaining = Duration.between(clock.instant(), refresh.getExpiresAt()).getSeconds();
        setRefresh(response, refresh.getTokenValue(), Math.max(0, remaining));
    }

    public void clearRefresh(HttpServletResponse response) {
        setRefresh(response, "", 0);
    }

    private void setRefresh(HttpServletResponse response, String value, long maxAge) {
        var cookie = ResponseCookie.from(refreshName, value).maxAge(maxAge);
        configure(cookie);
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.build().toString());
    }

    private void configure(ResponseCookie.ResponseCookieBuilder cookie) {
        cookie.path("/").httpOnly(true).secure(secure).sameSite("Lax");
    }
}
