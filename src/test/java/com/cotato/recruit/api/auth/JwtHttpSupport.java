package com.cotato.recruit.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.auth.jwt.JwtTestKeys;
import com.cotato.recruit.support.RedisTestConfiguration;
import java.io.IOException;
import java.net.HttpCookie;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@ActiveProfiles({"jwt", "redis"})
@Import(RedisTestConfiguration.class)
abstract class JwtHttpSupport extends GoogleHttpSupport {

    static final String REFRESH = "/api/auth/refresh";
    static final String LOGOUT = "/api/auth/logout";
    static final String ME = "/api/auth/me";

    @TempDir static Path directory;

    @DynamicPropertySource
    static void keys(DynamicPropertyRegistry registry) throws IOException {
        JwtTestKeys.writeKeys(directory).forEach((name, path) -> registry.add(name, path::toString));
    }

    Optional<HttpCookie> cookie(String name) {
        return cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals(name)).findFirst();
    }

    String csrf() throws Exception {
        var response = get("/api/auth/csrf");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(body(response).at("/data/headerName").asString()).isEqualTo("X-CSRF-TOKEN");
        return body(response).at("/data/token").asString();
    }

    HttpResponse<String> me(String access) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(ME)).header("Authorization", "Bearer " + access)
                .GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    String exchange(String csrf) throws Exception {
        var response = post(REFRESH, csrf);
        assertThat(response.statusCode()).isEqualTo(200);
        return body(response).at("/data/accessToken").asString();
    }

    void error(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue("Location").isEmpty()).isTrue();
        assertThat(body(response).path("code").asString()).isEqualTo(code);
    }
}
