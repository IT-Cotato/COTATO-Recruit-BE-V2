package com.cotato.recruit.domain.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class AuthPropertiesTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withPropertyValues("spring.profiles.active=test", "FRONTEND_BASE_URL=https://recruit.cotato.kr")
            .withUserConfiguration(PropertiesConfig.class);

    @EnableConfigurationProperties(AuthProperties.class)
    static class PropertiesConfig {}

    @Test
    void emptyLocalOriginDisablesLocalCors() {
        context.withPropertyValues("LOCAL_FRONTEND_BASE_URL=").run(app ->
                assertThat(app.getBean(AuthProperties.class).localFrontendBaseUrl()).isNull());
    }

    @Test
    void localOriginDoesNotReplaceTheLoginRedirectOrigin() {
        String local = "https://local-recruit.cotato.kr:3000";
        context.withPropertyValues("LOCAL_FRONTEND_BASE_URL=" + local).run(app -> {
            var properties = app.getBean(AuthProperties.class);
            assertThat(properties.localFrontendBaseUrl()).isEqualTo(URI.create(local));
            var policy = new LoginRedirectPolicy(properties, true);
            assertThat(policy.successUrl(null, "/")).isEqualTo("https://recruit.cotato.kr/");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://local-recruit.cotato.kr:3000", "https://local-recruit.cotato.kr:3001",
            "https://local-recruit.cotato.kr.example.org:3000", "https://localhost:3000",
            "https://user@local-recruit.cotato.kr:3000", "https://local-recruit.cotato.kr:3000/path",
            "https://local-recruit.cotato.kr:3000?query", "https://local-recruit.cotato.kr:3000#fragment", "*"
    })
    void rejectsUnapprovedLocalOriginsAtStartup(String origin) {
        context.withPropertyValues("LOCAL_FRONTEND_BASE_URL=" + origin).run(app -> {
            assertThat(app).hasFailed();
            assertThat(app.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class);
        });
    }
}
