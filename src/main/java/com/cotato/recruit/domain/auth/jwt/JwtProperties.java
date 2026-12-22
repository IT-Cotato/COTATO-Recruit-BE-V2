package com.cotato.recruit.domain.auth.jwt;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;

@ConfigurationProperties("app.auth.jwt")
public record JwtProperties(String issuer, Token access, Token refresh) {

    public JwtProperties {
        Assert.hasText(issuer, "JWT issuer is required");
        Assert.notNull(access, "Access Token settings are required");
        Assert.notNull(refresh, "Refresh Token settings are required");
        Assert.isTrue(!access.audience().equals(refresh.audience()), "JWT audiences must differ");
        Assert.isTrue(access.ttl().compareTo(refresh.ttl()) < 0, "Access Token TTL must be shorter");
    }

    public record Token(String audience, Duration ttl, Path privateKeyPath, Path publicKeyPath) {
        public Token {
            Assert.hasText(audience, "JWT audience is required");
            Assert.isTrue(ttl != null && ttl.getSeconds() > 0 && ttl.getNano() == 0,
                    "JWT TTL must be a positive number of whole seconds");
            Assert.notNull(privateKeyPath, "JWT private key path is required");
            Assert.notNull(publicKeyPath, "JWT public key path is required");
        }
    }
}
