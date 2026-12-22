package com.cotato.recruit.domain.auth.jwt;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("jwt")
@EnableConfigurationProperties(JwtProperties.class)
class JwtConfiguration {

    @Bean
    JwtTokenProvider jwtTokenProvider(JwtProperties properties, Clock clock) {
        return new JwtTokenProvider(properties, clock,
                JwtKeyPair.load(properties.access()), JwtKeyPair.load(properties.refresh()));
    }
}
