package com.cotato.recruit.domain.auth.jwt;

import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

final class JwtTestKeys {

    static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    static final UUID SID = UUID.randomUUID();
    static final JwtKeyPair ACCESS = generate();
    static final JwtKeyPair REFRESH = generate();

    static JwtProperties properties() {
        return new JwtProperties("cotato-recruit",
                settings("cotato-recruit-api", Duration.ofMinutes(15)),
                settings("cotato-recruit-refresh", Duration.ofDays(7)));
    }

    private static JwtProperties.Token settings(String audience, Duration ttl) {
        return new JwtProperties.Token(audience, ttl, java.nio.file.Path.of("unused-private"),
                java.nio.file.Path.of("unused-public"));
    }

    private static JwtKeyPair generate() {
        try {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            var pair = generator.generateKeyPair();
            return new JwtKeyPair((RSAPublicKey) pair.getPublic(), (RSAPrivateKey) pair.getPrivate());
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private JwtTestKeys() {}
}
