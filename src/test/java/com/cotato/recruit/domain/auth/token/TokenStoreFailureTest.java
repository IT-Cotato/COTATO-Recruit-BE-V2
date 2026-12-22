package com.cotato.recruit.domain.auth.token;

import static com.cotato.recruit.global.exception.ErrorCode.AUTH_STORE_UNAVAILABLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;

@DirtiesContext
@TestPropertySource(properties = "spring.data.redis.timeout=500ms")
class TokenStoreFailureTest extends TokenIntegrationSupport {

    @Test
    void timeoutDeniesEveryOperationAndRecoveryAllowsANewLogin(
            @Autowired @Qualifier("redisContainer") GenericContainer<?> container,
            @Autowired StringRedisTemplate redis) {
        long member = newMember();
        var pair = tokens.refresh(tokens.startLogin(member).getTokenValue());
        String refresh = pair.refreshToken().getTokenValue();

        // 이 테스트 전용 컨테이너의 응답을 멈춰 실제 클라이언트 타임아웃을 발생시킨다.
        var docker = container.getDockerClient();
        docker.pauseContainerCmd(container.getContainerId()).exec();
        try {
            rejects(AUTH_STORE_UNAVAILABLE, () -> tokens.startLogin(member));
            rejects(AUTH_STORE_UNAVAILABLE, () -> tokens.authenticate(pair.accessToken().getTokenValue()));
            rejects(AUTH_STORE_UNAVAILABLE, () -> tokens.refresh(refresh));
            rejects(AUTH_STORE_UNAVAILABLE, () -> tokens.logout(refresh));
        } finally {
            docker.unpauseContainerCmd(container.getContainerId()).exec();
        }

        // 시간 초과된 쓰기의 적용 여부는 불명확하다. 읽기만 재시도하고 신규 로그인으로 복구를 검증한다.
        await().atMost(Duration.ofSeconds(10)).ignoreExceptions()
                .until(() -> Boolean.FALSE.equals(redis.hasKey("test:recovery:probe")));
        var recovered = tokens.refresh(tokens.startLogin(member).getTokenValue());
        assertThat(tokens.authenticate(recovered.accessToken().getTokenValue()).getId()).isEqualTo(member);
    }
}
