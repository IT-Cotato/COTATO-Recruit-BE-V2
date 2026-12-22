package com.cotato.recruit.domain.auth.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class JwtConfigurationTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withBean(Clock.class, Clock::systemUTC)
            .withUserConfiguration(JwtConfiguration.class);

    @TempDir Path directory;

    @Test
    void disabledByDefaultWithoutKeys() {
        context.withPropertyValues("spring.profiles.active=test").run(app -> {
            assertThat(app).hasNotFailed().doesNotHaveBean(JwtTokenProvider.class);
        });
    }

    @Test
    void readsSeparatePemPairsAndDefaultLifetimes() throws IOException {
        configured(JwtTestKeys.ACCESS, JwtTestKeys.REFRESH).run(app -> {
            assertThat(app).hasNotFailed().hasSingleBean(JwtTokenProvider.class);
            var settings = app.getBean(JwtProperties.class);
            assertThat(settings.access().ttl()).isEqualTo(Duration.ofMinutes(15));
            assertThat(settings.refresh().ttl()).isEqualTo(Duration.ofDays(7));
            assertThat(settings.access().audience()).isNotEqualTo(settings.refresh().audience());
        });
    }

    @Test
    void missingFilePreventsStartup() throws IOException {
        configured(JwtTestKeys.ACCESS, JwtTestKeys.REFRESH)
                .withPropertyValues("JWT_ACCESS_PRIVATE_KEY_PATH=" + directory.resolve("missing.pem"))
                .run(app -> assertThat(app).hasFailed());
    }

    @Test
    void cannotReuseTheAccessKeyForRefresh() throws IOException {
        configured(JwtTestKeys.ACCESS, JwtTestKeys.ACCESS).run(app -> {
            assertThat(app).hasFailed();
            assertThat(app.getStartupFailure()).hasRootCauseMessage(
                    "Access and Refresh Tokens must use separate RSA keys");
        });
    }

    @Test
    void rejectsMismatchedKeyPair() {
        assertThatThrownBy(() -> new JwtKeyPair(JwtTestKeys.ACCESS.publicKey(), JwtTestKeys.REFRESH.privateKey()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsInvalidLifetimeOrAudience() {
        var properties = JwtTestKeys.properties();
        var access = properties.access();
        assertThatThrownBy(() -> new JwtProperties.Token("api", Duration.ZERO,
                access.privateKeyPath(), access.publicKeyPath())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtProperties(properties.issuer(), properties.refresh(), access))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtProperties(properties.issuer(), access, access))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("JWT audiences must differ");
    }

    private ApplicationContextRunner configured(JwtKeyPair access, JwtKeyPair refresh) throws IOException {
        var paths = JwtTestKeys.writeKeys(directory, access, refresh);
        return context.withPropertyValues("spring.profiles.active=test,jwt")
                .withPropertyValues(paths.entrySet().stream()
                        .map(entry -> entry.getKey() + "=" + entry.getValue()).toArray(String[]::new));
    }
}
