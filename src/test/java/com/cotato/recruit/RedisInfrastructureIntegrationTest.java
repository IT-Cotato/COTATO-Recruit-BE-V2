package com.cotato.recruit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.cotato.recruit.support.MySqlTestConfiguration;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.session.Session;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;

@SpringBootTest
@ActiveProfiles({"test", "redis"})
@Import(MySqlTestConfiguration.class)
class RedisInfrastructureIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class RedisTestConfiguration {
        private final String password = UUID.randomUUID().toString();

        @Bean
        GenericContainer<?> redisContainer() {
            return new GenericContainer<>("redis:8.2-alpine")
                    .withExposedPorts(6379)
                    .withEnv("REDIS_PASSWORD", password)
                    .withCommand("sh", "-ec", "printf 'requirepass %s\\n' \"$REDIS_PASSWORD\" | redis-server -");
        }

        @Bean
        DynamicPropertyRegistrar redisProperties(@Qualifier("redisContainer") GenericContainer<?> redis) {
            return registry -> {
                registry.add("REDIS_HOST", redis::getHost);
                registry.add("REDIS_PORT", () -> redis.getMappedPort(6379));
                registry.add("REDIS_PASSWORD", () -> password);
            };
        }
    }

    @Autowired StringRedisTemplate redis;

    @Test
    void redisRequiresAuthenticationAndReportsUp(@Autowired HealthEndpoint health,
            @Autowired @Qualifier("redisContainer") GenericContainer<?> container) throws Exception {
        assertThat(container.execInContainer("redis-cli", "PING").getStdout()).contains("NOAUTH");
        assertThat(health.healthForPath("redis").getStatus()).isEqualTo(Status.UP);
    }

    @Test
    void storesReadsAndDeletesAKey() {
        String key = "test:redis:delete";
        redis.opsForValue().set(key, "value", Duration.ofMinutes(1));
        assertThat(redis.opsForValue().get(key)).isEqualTo("value");
        assertThat(redis.delete(key)).isTrue();
        assertThat(redis.hasKey(key)).isFalse();
    }

    @Test
    void expiresAKeyAutomatically() {
        String key = "test:redis:expiry";
        redis.opsForValue().set(key, "value", Duration.ofSeconds(1));
        assertThat(redis.hasKey(key)).isTrue();
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(redis.hasKey(key)).isFalse());
    }

    @Test
    void sessionsStillUseJdbc(@Autowired JdbcIndexedSessionRepository sessions) {
        var session = sessions.createSession();
        String id = ((Session) session).getId();
        sessions.save(session);
        try {
            assertThat(sessions.findById(id)).isNotNull();
        } finally {
            sessions.deleteById(id);
        }
    }
}
