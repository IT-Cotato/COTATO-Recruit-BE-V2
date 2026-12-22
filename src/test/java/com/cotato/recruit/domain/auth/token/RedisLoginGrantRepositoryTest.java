package com.cotato.recruit.domain.auth.token;

import static com.cotato.recruit.global.exception.ErrorCode.AUTH_LOGIN_REVOKED;
import static com.cotato.recruit.global.exception.ErrorCode.AUTH_REFRESH_REUSED;
import static com.cotato.recruit.global.exception.ErrorCode.AUTH_STORE_UNAVAILABLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class RedisLoginGrantRepositoryTest extends TokenIntegrationSupport {

    @Autowired LoginGrantRepository grants;
    @Autowired StringRedisTemplate redis;

    private final UUID sid = UUID.randomUUID();
    private final String key = "recruit:test:auth:grant:{" + sid + "}";
    private final long memberId = Long.MAX_VALUE;
    private final Instant expiry = Instant.now().plus(Duration.ofDays(7));
    private final String first = LoginGrant.hash("first");
    private final String second = LoginGrant.hash("second");

    @Test
    void onlyStoresFourFieldsAndProtectsExistingLogin() {
        grants.create(new LoginGrant(sid, memberId, 1, first, expiry));
        rejects(AUTH_STORE_UNAVAILABLE, () -> grants.create(new LoginGrant(sid, 1, 1, second, expiry)));
        assertThat(redis.opsForHash().entries(key)).isEqualTo(Map.of(
                "memberId", Long.toString(memberId), "generation", "1", "refreshTokenHash", first,
                "absoluteExpiresAt", Long.toString(expiry.toEpochMilli())));
        assertThat(first).matches("[0-9a-f]{64}");
        assertThat(ttlMillis()).isBetween(3_500_000L, 3_600_000L);
    }

    @Test
    void touchAndRotationRenewIdleTimeout() {
        grants.create(new LoginGrant(sid, memberId, 1, first, expiry));
        redis.expire(key, Duration.ofSeconds(10));
        grants.touch(sid, memberId);
        assertThat(ttlMillis()).isBetween(3_500_000L, 3_600_000L);
        redis.expire(key, Duration.ofSeconds(10));
        grants.rotate(new LoginGrant(sid, memberId, 2, second, expiry), first);
        assertThat(ttlMillis()).isBetween(3_500_000L, 3_600_000L);
        assertThat(redis.opsForHash().get(key, "generation")).isEqualTo("2");
        assertThat(redis.opsForHash().get(key, "refreshTokenHash")).isEqualTo(second);
    }

    @Test
    void neitherActivityNorRotationExtendsAbsoluteExpiry() {
        Instant end = Instant.now().plusSeconds(30);
        grants.create(new LoginGrant(sid, memberId, 1, first, end));
        assertThat(ttlMillis()).isBetween(15_000L, 31_000L);
        grants.touch(sid, memberId);
        assertThat(ttlMillis()).isBetween(15_000L, 31_000L);
        grants.rotate(new LoginGrant(sid, memberId, 2, second, end), first);
        assertThat(ttlMillis()).isBetween(15_000L, 31_000L);
        assertThat(redis.opsForHash().get(key, "absoluteExpiresAt")).isEqualTo(Long.toString(end.toEpochMilli()));
    }

    @Test
    void expiredLoginCannotBeCreatedOrResurrected() {
        rejects(AUTH_LOGIN_REVOKED, () -> grants.create(new LoginGrant(sid, memberId, 1, first, Instant.EPOCH)));
        grants.create(new LoginGrant(sid, memberId, 1, first, expiry));
        redis.expire(key, Duration.ofMillis(100));
        await().atMost(Duration.ofSeconds(5)).until(() -> !redis.hasKey(key));
        rejects(AUTH_LOGIN_REVOKED, () -> grants.touch(sid, memberId));
        rejects(AUTH_LOGIN_REVOKED, () -> grants.rotate(new LoginGrant(sid, memberId, 2, second, expiry), first));
        assertThat(redis.hasKey(key)).isFalse();
    }

    @Test
    void adjacentLargeMemberIdsCannotChangeEachOthersLogin() {
        grants.create(new LoginGrant(sid, memberId, 1, first, expiry));
        long other = memberId - 1;
        rejects(AUTH_LOGIN_REVOKED, () -> grants.touch(sid, other));
        rejects(AUTH_LOGIN_REVOKED, () -> grants.revoke(sid, other));
        rejects(AUTH_LOGIN_REVOKED, () -> grants.rotate(new LoginGrant(sid, other, 2, second, expiry), first));
        grants.touch(sid, memberId);
    }

    @Test
    void sameGenerationWithDifferentHashRevokesLogin() {
        grants.create(new LoginGrant(sid, memberId, 1, first, expiry));
        rejects(AUTH_REFRESH_REUSED, () -> grants.rotate(new LoginGrant(sid, memberId, 2, second, expiry), second));
        assertThat(redis.hasKey(key)).isFalse();
    }

    @Test
    void wrongGenerationWithMatchingHashRevokesLogin() {
        grants.create(new LoginGrant(sid, memberId, 1, first, expiry));
        rejects(AUTH_REFRESH_REUSED, () -> grants.rotate(new LoginGrant(sid, memberId, 3, second, expiry), first));
        assertThat(redis.hasKey(key)).isFalse();
    }

    @Test
    void missingExpiryIsNotTreatedAsAnActiveLogin() {
        grants.create(new LoginGrant(sid, memberId, 1, first, expiry));
        redis.persist(key);
        rejects(AUTH_STORE_UNAVAILABLE, () -> grants.touch(sid, memberId));
        grants.revoke(sid, memberId);
        assertThat(redis.hasKey(key)).isFalse();
    }

    private long ttlMillis() {
        return redis.getExpire(key, TimeUnit.MILLISECONDS);
    }
}
