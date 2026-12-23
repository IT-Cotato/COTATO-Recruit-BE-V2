package com.cotato.recruit.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.member.repository.MemberRepository;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.support.MySqlTestConfiguration;
import com.cotato.recruit.support.StubGoogleProvider;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistrar;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import({MySqlTestConfiguration.class, GoogleHttpSupport.ProviderConfiguration.class})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
abstract class GoogleHttpSupport {

    @TestConfiguration(proxyBeanMethods = false)
    static class ProviderConfiguration {

        @Bean
        StubGoogleProvider google() {
            return new StubGoogleProvider();
        }

        @Bean
        DynamicPropertyRegistrar endpoints(StubGoogleProvider google) {
            return registry -> {
                String provider = "spring.security.oauth2.client.provider.google.";
                registry.add(provider + "authorization-uri", () -> google.url("/authorize"));
                registry.add(provider + "token-uri", () -> google.url("/token"));
                registry.add(provider + "jwk-set-uri", () -> google.url("/jwks"));
                registry.add(provider + "user-info-uri", () -> google.url("/userinfo"));
                registry.add("spring.security.oauth2.client.registration.google.redirect-uri",
                        () -> "{baseUrl}/login/oauth2/code/google");
            };
        }
    }

    @Autowired StubGoogleProvider google;
    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired MemberRepository members;
    @Autowired MemberLoginService logins;
    @Autowired JdbcTemplate jdbc;
    @Autowired JdbcIndexedSessionRepository sessions;
    @Autowired OAuth2AuthorizedClientService authorizedClients;
    CookieManager cookies;
    HttpClient client;

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM SPRING_SESSION");
        jdbc.update("DELETE FROM member_role_histories");
        members.deleteAll();
        google.reset();
        cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        client = HttpClient.newBuilder().cookieHandler(cookies).followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(10)).build();
    }

    HttpResponse<String> logoutPreflight(String origin) throws Exception {
        return preflight(origin, "/api/auth/logout", "POST", "X-CSRF-TOKEN");
    }

    HttpResponse<String> preflight(String origin, String path, String method, String headers) throws Exception {
        var request = HttpRequest.newBuilder(uri(path))
                .header("Origin", origin)
                .header("Access-Control-Request-Method", method)
                .header("Access-Control-Request-Headers", headers)
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    java.util.Collection<String> successFields(JsonNode spec, String path, String method) {
        var schema = spec.path("paths").path(path).path(method).at("/responses/200/content/application~1json/schema");
        var envelope = spec.at(schema.path("$ref").asString().substring(1));
        var data = envelope.at("/properties/data/$ref").asString();
        return spec.at(data.substring(1)).path("properties").propertyNames();
    }

    URI start() throws Exception {
        return start("returnTo=%2Fmypage");
    }

    URI start(String query) throws Exception {
        var response = get("/oauth2/authorization/google?" + query);
        assertThat(response.statusCode()).isEqualTo(302);
        return URI.create(response.headers().firstValue("Location").orElseThrow());
    }

    HttpResponse<String> login(StubGoogleProvider.Fault fault) throws Exception {
        return completeLogin(start(), fault, "");
    }

    HttpResponse<String> completeLogin(URI authorization, StubGoogleProvider.Fault fault, String extraQuery)
            throws Exception {
        String code = google.codeFor(authorization, fault);
        String state = StubGoogleProvider.query(authorization.getRawQuery()).get("state");
        return get("/login/oauth2/code/google?code=" + encode(code) + "&state=" + encode(state) + extraQuery);
    }

    HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> post(String path, String csrf) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path)).header("X-CSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> patchRole(long targetId, String payload, String csrf, String access) throws Exception {
        var request = HttpRequest.newBuilder(uri("/api/admin/members/" + targetId + "/role"))
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(payload));
        if (csrf != null) request.header("X-CSRF-TOKEN", csrf);
        if (access != null) request.header("Authorization", "Bearer " + access);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    JsonNode body(HttpResponse<String> response) { return json.readTree(response.body()); }
    URI uri(String path) { return URI.create("http://127.0.0.1:" + port + path); }
    String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
}
