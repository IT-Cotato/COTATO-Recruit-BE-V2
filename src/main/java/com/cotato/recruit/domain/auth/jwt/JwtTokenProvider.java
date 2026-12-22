package com.cotato.recruit.domain.auth.jwt;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.util.Assert;

/** 서비스 토큰의 서명과 클레임만 다룬다. 로그인 상태와 현재 권한은 호출자가 별도로 검사한다. */
public final class JwtTokenProvider {

    private final JwtProperties properties;
    private final Clock clock;
    private final JwtEncoder accessEncoder;
    private final JwtEncoder refreshEncoder;

    JwtTokenProvider(JwtProperties properties, Clock clock, JwtKeyPair accessKey, JwtKeyPair refreshKey) {
        Assert.isTrue(!accessKey.publicKey().getModulus().equals(refreshKey.publicKey().getModulus()),
                "Access and Refresh Tokens must use separate RSA keys");
        this.properties = properties;
        this.clock = clock;
        this.accessEncoder = encoder(accessKey);
        this.refreshEncoder = encoder(refreshKey);
    }

    public Jwt issueAccessToken(long memberId, UUID sid) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        var claims = claims(memberId, sid, now, JwtTokenType.ACCESS, properties.access())
                .expiresAt(now.plus(properties.access().ttl()));
        return encode(accessEncoder, JwtTokenType.ACCESS, claims);
    }

    public Jwt issueRefreshToken(long memberId, UUID sid) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        return refreshToken(memberId, sid, 1, now, now.plus(properties.refresh().ttl()));
    }

    /** 재발급 시 최초 로그인에서 정한 만료 시각을 그대로 사용한다. 세대 교체는 저장소의 책임이다. */
    public Jwt issueRefreshToken(long memberId, UUID sid, long generation, Instant absoluteExpiresAt) {
        Assert.isTrue(generation > 1, "A renewed Refresh Token requires generation > 1");
        Assert.notNull(absoluteExpiresAt, "Refresh Token expiry is required");
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant expiry = absoluteExpiresAt.truncatedTo(ChronoUnit.SECONDS);
        Assert.isTrue(expiry.isAfter(now) && !expiry.isAfter(now.plus(properties.refresh().ttl())),
                "Refresh Token expiry outside the allowed lifetime");
        return refreshToken(memberId, sid, generation, now, expiry);
    }

    private Jwt refreshToken(long memberId, UUID sid, long generation, Instant now, Instant expiry) {
        var claims = claims(memberId, sid, now, JwtTokenType.REFRESH, properties.refresh())
                .claim("generation", generation).expiresAt(expiry);
        return encode(refreshEncoder, JwtTokenType.REFRESH, claims);
    }

    private JwtClaimsSet.Builder claims(long memberId, UUID sid, Instant now, JwtTokenType type,
            JwtProperties.Token settings) {
        Assert.isTrue(memberId > 0, "A positive member ID is required");
        Assert.notNull(sid, "Login ID is required");
        return JwtClaimsSet.builder()
                .issuer(properties.issuer()).audience(List.of(settings.audience()))
                .subject(Long.toString(memberId)).claim("sid", sid.toString())
                .id(UUID.randomUUID().toString()).issuedAt(now).claim("token_type", type.name());
    }

    private static JwtEncoder encoder(JwtKeyPair key) {
        return NimbusJwtEncoder.withKeyPair(key.publicKey(), key.privateKey())
                .algorithm(SignatureAlgorithm.RS256).build();
    }

    private static Jwt encode(JwtEncoder encoder, JwtTokenType type, JwtClaimsSet.Builder claims) {
        var header = JwsHeader.with(SignatureAlgorithm.RS256).type(type.headerType).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims.build()));
    }
}
