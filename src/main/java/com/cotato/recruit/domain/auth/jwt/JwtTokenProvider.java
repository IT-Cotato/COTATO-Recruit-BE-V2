package com.cotato.recruit.domain.auth.jwt;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.util.Assert;

/** 서비스 토큰의 서명과 클레임만 다룬다. 로그인 상태와 현재 권한은 호출자가 별도로 검사한다. */
public final class JwtTokenProvider {

    private final JwtProperties properties;
    private final Clock clock;
    private final JwtEncoder accessEncoder;
    private final JwtEncoder refreshEncoder;
    private final JwtDecoder accessDecoder;
    private final JwtDecoder refreshDecoder;

    JwtTokenProvider(JwtProperties properties, Clock clock, JwtKeyPair accessKey, JwtKeyPair refreshKey) {
        Assert.isTrue(!accessKey.publicKey().getModulus().equals(refreshKey.publicKey().getModulus()),
                "Access and Refresh Tokens must use separate RSA keys");
        this.properties = properties;
        this.clock = clock;
        this.accessEncoder = encoder(accessKey);
        this.refreshEncoder = encoder(refreshKey);
        this.accessDecoder = decoder(accessKey, JwtTokenType.ACCESS, properties.access());
        this.refreshDecoder = decoder(refreshKey, JwtTokenType.REFRESH, properties.refresh());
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

    /** 검증한 원본에서 다음 세대의 후보를 만든다. 실제 교체와 재사용 판정은 저장소의 책임이다. */
    public Jwt issueNextRefreshToken(String currentToken) {
        Jwt current = verifyRefreshToken(currentToken);
        Number generation = current.getClaim("generation");
        if (generation.longValue() == Long.MAX_VALUE) {
            throw new JwtVerificationException(JwtVerificationException.Reason.INVALID);
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        if (!now.isBefore(current.getExpiresAt())) {
            throw new JwtVerificationException(JwtVerificationException.Reason.EXPIRED);
        }
        return refreshToken(Long.parseLong(current.getSubject()), UUID.fromString(current.getClaimAsString("sid")),
                generation.longValue() + 1, now, current.getExpiresAt());
    }

    public Jwt verifyAccessToken(String token) {
        return verify(accessDecoder, token);
    }

    public Jwt verifyRefreshToken(String token) {
        return verify(refreshDecoder, token);
    }

    private JwtDecoder decoder(JwtKeyPair key, JwtTokenType type, JwtProperties.Token settings) {
        // 기본 JWT 타입 검사 대신 서비스 전용 typ을 JwtClaimsValidator에서 필수 검사한다.
        var decoder = NimbusJwtDecoder.withPublicKey(key.publicKey())
                .signatureAlgorithm(SignatureAlgorithm.RS256).validateType(false).build();
        var converter = MappedJwtClaimSetConverter.withDefaults(Map.of());
        decoder.setClaimSetConverter(claims -> {
            // Spring의 기본 변환기는 iat 누락 시 exp - 1초를 채우므로 변환 전에 확인한다.
            if (claims.get("iat") == null) throw new BadJwtException("Missing iat");
            return converter.convert(claims);
        });
        decoder.setJwtValidator(new JwtClaimsValidator(properties.issuer(), settings, type, clock));
        return decoder;
    }

    private static Jwt verify(JwtDecoder decoder, String token) {
        if (token == null || token.isBlank()) {
            throw new JwtVerificationException(JwtVerificationException.Reason.INVALID);
        }
        try {
            return decoder.decode(token);
        } catch (JwtValidationException ex) {
            throw new JwtVerificationException(ex.getErrors().contains(JwtClaimsValidator.EXPIRED)
                    ? JwtVerificationException.Reason.EXPIRED : JwtVerificationException.Reason.INVALID);
        } catch (JwtException | IllegalArgumentException ex) {
            throw new JwtVerificationException(JwtVerificationException.Reason.INVALID);
        }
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
