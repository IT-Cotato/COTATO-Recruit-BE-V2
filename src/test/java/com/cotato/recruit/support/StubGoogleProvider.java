package com.cotato.recruit.support;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.json.JsonMapper;

/** 테스트 전용 루프백 OIDC 서버. 실제 Google 계정이나 비밀 키를 사용하지 않는다. */
public final class StubGoogleProvider implements AutoCloseable {

    public enum Fault { NONE, SIGNATURE, AUDIENCE, ISSUER, NONCE, EXPIRED, UNVERIFIED_EMAIL }

    private record Grant(Map<String, String> authorization, Fault fault) {}
    private final HttpServer server;
    private final RSAKey key;
    private final RSAKey otherKey;
    private final JsonMapper json = JsonMapper.builder().build();
    private final Map<String, Grant> grants = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Object>> profiles = new ConcurrentHashMap<>();
    public final AtomicInteger tokenRequests = new AtomicInteger();
    public final AtomicInteger verifiedPkceRequests = new AtomicInteger();

    public StubGoogleProvider() {
        try {
            key = new RSAKeyGenerator(2048).keyID("local-test-key").generate();
            otherKey = new RSAKeyGenerator(2048).keyID("local-test-key").generate();
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/jwks", exchange -> respond(exchange, 200, new JWKSet(key.toPublicJWK()).toString()));
            server.createContext("/token", this::token);
            server.createContext("/userinfo", this::userinfo);
            server.start();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        } catch (JOSEException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    public String codeFor(URI authorizationUrl, Fault fault) {
        String code = UUID.randomUUID().toString();
        grants.put(code, new Grant(query(authorizationUrl.getRawQuery()), fault));
        return code;
    }

    public void reset() {
        grants.clear();
        profiles.clear();
        tokenRequests.set(0);
        verifiedPkceRequests.set(0);
    }

    private void token(HttpExchange exchange) throws IOException {
        tokenRequests.incrementAndGet();
        var form = query(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        Grant grant = grants.remove(form.get("code"));
        if (grant == null) {
            respond(exchange, 400, "{\"error\":\"invalid_grant\"}");
            return;
        }
        try {
            String verifier = form.getOrDefault("code_verifier", "");
            String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            if (!challenge.equals(grant.authorization().get("code_challenge"))) {
                respond(exchange, 400, "{\"error\":\"invalid_grant\"}");
                return;
            }
            verifiedPkceRequests.incrementAndGet();
            var claims = profile(grant.fault());
            String access = "local-test-" + UUID.randomUUID();
            profiles.put(access, claims);
            Instant now = Instant.now();
            var builder = new JWTClaimsSet.Builder()
                    .issuer(grant.fault() == Fault.ISSUER ? "https://other.example.com" : "https://accounts.google.com")
                    .audience(grant.fault() == Fault.AUDIENCE ? "other-client" : "test-google-client")
                    .issueTime(Date.from(now.minusSeconds(grant.fault() == Fault.EXPIRED ? 900 : 5)))
                    .expirationTime(Date.from(now.plusSeconds(grant.fault() == Fault.EXPIRED ? -600 : 300)))
                    .claim("nonce", grant.fault() == Fault.NONCE ? "wrong-nonce" : grant.authorization().get("nonce"));
            claims.forEach(builder::claim);
            var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), builder.build());
            jwt.sign(new RSASSASigner(grant.fault() == Fault.SIGNATURE ? otherKey : key));
            respond(exchange, 200, json.writeValueAsString(Map.of("access_token", access, "token_type", "Bearer",
                    "expires_in", 300, "scope", "openid email profile", "id_token", jwt.serialize())));
        } catch (Exception exception) {
            // 인증 자료가 예외 메시지나 서버 로그로 출력되지 않게 고정 응답만 제공한다.
            respond(exchange, 500, "{\"error\":\"server_error\"}");
        }
    }

    private void userinfo(HttpExchange exchange) throws IOException {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        var profile = header == null ? null : profiles.get(header.replaceFirst("^Bearer ", ""));
        respond(exchange, profile == null ? 401 : 200,
                profile == null ? "{}" : json.writeValueAsString(profile));
    }

    private Map<String, Object> profile(Fault fault) {
        return Map.of("sub", "test-google-subject", "email", "member@example.com", "name", "test member",
                "email_verified", fault != Fault.UNVERIFIED_EMAIL, "role", "MASTER");
    }

    private void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var out = exchange.getResponseBody()) { out.write(bytes); }
    }

    public static Map<String, String> query(String raw) {
        var result = new HashMap<String, String>();
        if (raw == null || raw.isEmpty()) return result;
        for (String part : raw.split("&")) {
            String[] pair = part.split("=", 2);
            result.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                    pair.length == 2 ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "");
        }
        return result;
    }

    @Override
    public void close() { server.stop(0); }
}
