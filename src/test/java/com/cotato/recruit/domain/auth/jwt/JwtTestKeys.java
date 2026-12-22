package com.cotato.recruit.domain.auth.jwt;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

public final class JwtTestKeys {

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

    public static JwtTokenProvider providerAt(Instant instant) {
        return new JwtTokenProvider(properties(), Clock.fixed(instant, ZoneOffset.UTC), ACCESS, REFRESH);
    }

    public static Map<String, Path> writeKeys(Path directory) throws IOException {
        return writeKeys(directory, ACCESS, REFRESH);
    }

    static Map<String, Path> writeKeys(Path directory, JwtKeyPair access, JwtKeyPair refresh) throws IOException {
        return Map.of(
                "JWT_ACCESS_PRIVATE_KEY_PATH", pem(directory, "access-private", "PRIVATE", access.privateKey().getEncoded()),
                "JWT_ACCESS_PUBLIC_KEY_PATH", pem(directory, "access-public", "PUBLIC", access.publicKey().getEncoded()),
                "JWT_REFRESH_PRIVATE_KEY_PATH", pem(directory, "refresh-private", "PRIVATE", refresh.privateKey().getEncoded()),
                "JWT_REFRESH_PUBLIC_KEY_PATH", pem(directory, "refresh-public", "PUBLIC", refresh.publicKey().getEncoded()));
    }

    private static Path pem(Path directory, String name, String type, byte[] bytes) throws IOException {
        String data = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(bytes);
        return Files.writeString(directory.resolve(name + ".pem"),
                "-----BEGIN " + type + " KEY-----\n" + data + "\n-----END " + type + " KEY-----\n");
    }

    private JwtTestKeys() {}
}
