package com.cotato.recruit.domain.auth.token;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;

@ConfigurationProperties("app.auth.grants")
record LoginGrantProperties(String namespace, Duration idleTimeout) {

    LoginGrantProperties {
        Assert.isTrue(namespace != null && namespace.matches("[a-zA-Z0-9_-]+"), "Invalid Redis namespace");
        Assert.isTrue(idleTimeout != null && idleTimeout.toMillis() > 0, "Login idle timeout must be positive");
    }
}
