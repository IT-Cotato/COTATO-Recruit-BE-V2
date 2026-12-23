package com.cotato.recruit.global.config;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;

@Configuration(proxyBeanMethods = false)
public class TimeConfig {

    // JDBC가 LocalDateTime을 Timestamp로 바꿀 때 JVM 기본 시간대를 사용한다.
    public static void requireUtcJvm() {
        if (!ZoneOffset.UTC.equals(ZoneId.systemDefault().normalized())) {
            throw new IllegalStateException(
                    "JVM 기본 시간대가 UTC여야 합니다. TZ=UTC 또는 -Duser.timezone=UTC로 실행하세요.");
        }
    }

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public DateTimeProvider auditingDateTimeProvider(Clock clock) {
        return () -> Optional.of(LocalDateTime.now(clock));
    }
}
