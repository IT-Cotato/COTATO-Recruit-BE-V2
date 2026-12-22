package com.cotato.recruit.support;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;

@TestConfiguration(proxyBeanMethods = false)
public class RedisTestConfiguration {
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
            registry.add("REDIS_USERNAME", () -> "default");
            registry.add("REDIS_PASSWORD", () -> password);
        };
    }
}
