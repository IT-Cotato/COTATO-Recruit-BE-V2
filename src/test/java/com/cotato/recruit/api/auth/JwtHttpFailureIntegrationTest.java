package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;

@TestPropertySource(properties = {
        "spring.data.redis.timeout=500ms",
        "LOCAL_FRONTEND_BASE_URL=https://local-recruit.cotato.kr:3000"
})
class JwtHttpFailureIntegrationTest extends JwtHttpSupport {

    @Test
    void redisTimeoutFailsClosedAndANewLoginWorksAfterRecovery(
            @Autowired @Qualifier("redisContainer") GenericContainer<?> container,
            @Autowired StringRedisTemplate redis) throws Exception {
        login(NONE);
        String csrf = csrf();
        String access = exchange(csrf);
        String before = cookie("RECRUIT_REFRESH").orElseThrow().getValue();
        var docker = container.getDockerClient();
        docker.pauseContainerCmd(container.getContainerId()).exec();
        try {
            error(me(access), 503, "AUTH-011");
            error(post(REFRESH, csrf), 503, "AUTH-011");
            error(post(LOGOUT, csrf), 503, "AUTH-011");
            assertThat(cookie("RECRUIT_REFRESH").orElseThrow().getValue().equals(before)).isTrue();
            var failed = login(NONE);
            assertThat(failed.statusCode()).isEqualTo(302);
            assertThat(failed.headers().firstValue("Location").orElseThrow()
                    .equals("http://localhost:3000/login?authError=AUTH-011")).isTrue();
            assertThat(failed.headers().allValues("Set-Cookie").stream()
                    .noneMatch(header -> header.startsWith("RECRUIT_REFRESH="))).isTrue();
            var local = completeLogin(start("client=local"), NONE, "");
            assertThat(local.statusCode()).isEqualTo(302);
            assertThat(local.headers().firstValue("Location"))
                    .contains("https://local-recruit.cotato.kr:3000/login?authError=AUTH-011");
            assertThat(cookie("RECRUIT_REFRESH").orElseThrow().getValue().equals(before)).isTrue();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM SPRING_SESSION", Integer.class)).isZero();
        } finally {
            docker.unpauseContainerCmd(container.getContainerId()).exec();
        }

        // 응답을 못 받은 교체를 반복하지 않고 새 Google 로그인으로 복구한다.
        await().atMost(Duration.ofSeconds(10)).ignoreExceptions()
                .until(() -> Boolean.FALSE.equals(redis.hasKey("test:recovery:probe")));
        login(NONE);
        assertThat(me(exchange(csrf())).statusCode()).isEqualTo(200);
    }
}
