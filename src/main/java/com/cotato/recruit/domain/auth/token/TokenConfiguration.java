package com.cotato.recruit.domain.auth.token;

import com.cotato.recruit.domain.auth.jwt.JwtTokenProvider;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration(proxyBeanMethods = false)
@Profile("jwt & redis")
@EnableConfigurationProperties(LoginGrantProperties.class)
class TokenConfiguration {

    @Bean
    LoginGrantRepository loginGrantRepository(StringRedisTemplate redis, LoginGrantProperties properties) {
        return new RedisLoginGrantRepository(redis, properties);
    }

    @Bean
    TokenService tokenService(JwtTokenProvider jwt, LoginGrantRepository grants, MemberLoginService members) {
        return new TokenService(jwt, grants, members);
    }
}
