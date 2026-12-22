package com.cotato.recruit.domain.auth;

import java.net.URI;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class LoginRedirectPolicy {

    private static final Set<String> RETURN_PREFIXES = Set.of("/recruitments", "/mypage", "/admin");
    private final String frontendOrigin;

    public LoginRedirectPolicy(AuthProperties properties) {
        frontendOrigin = properties.frontendBaseUrl().toString().replaceFirst("/$", "");
    }

    public String validateReturnTo(String value) {
        if (value == null || value.isEmpty()) return "/";
        if (!value.startsWith("/") || value.startsWith("//") || value.contains("\\")
                || value.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid return path");
        }
        URI uri = URI.create(value);
        String path = uri.getRawPath();
        if (uri.isAbsolute() || uri.getRawAuthority() != null || uri.getRawFragment() != null
                || path == null || path.contains("%") || !uri.normalize().equals(uri)
                || !("/".equals(path) || RETURN_PREFIXES.stream()
                        .anyMatch(prefix -> path.equals(prefix) || path.startsWith(prefix + "/")))) {
            throw new IllegalArgumentException("Invalid return path");
        }
        return uri.toASCIIString();
    }

    public String successUrl(String returnTo) {
        return frontendOrigin + validateReturnTo(returnTo);
    }

    public String failureUrl(String errorCode) {
        return frontendOrigin + "/login?authError=" + errorCode;
    }
}
