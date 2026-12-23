package com.cotato.recruit.domain.auth;

import java.net.URI;
import java.util.List;
import java.util.Set;

public class LoginRedirectPolicy {

    private static final Set<String> RETURN_PREFIXES = Set.of("/recruitments", "/mypage", "/admin");
    private final String frontendOrigin;
    private final String localOrigin;

    public LoginRedirectPolicy(AuthProperties properties, boolean jwtEnabled) {
        frontendOrigin = properties.frontendBaseUrl().toString().replaceFirst("/$", "");
        localOrigin = jwtEnabled && properties.localFrontendBaseUrl() != null
                ? properties.localFrontendBaseUrl().toString() : null;
    }

    public List<String> allowedClients() {
        return localOrigin == null ? List.of("web") : List.of("web", "local");
    }

    public String validateClient(String value) {
        if (value == null) return "web";
        if (!allowedClients().contains(value)) throw new IllegalArgumentException("Invalid login client");
        return value;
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

    public String successUrl(String client, String returnTo) {
        return origin(client) + validateReturnTo(returnTo);
    }

    public String failureUrl(String client, String errorCode) {
        return origin(client) + "/login?authError=" + errorCode;
    }

    private String origin(String client) {
        return "local".equals(client) && localOrigin != null ? localOrigin : frontendOrigin;
    }
}
