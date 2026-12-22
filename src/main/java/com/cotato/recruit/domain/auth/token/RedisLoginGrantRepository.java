package com.cotato.recruit.domain.auth.token;

import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

final class RedisLoginGrantRepository implements LoginGrantRepository {

    private static final RedisScript<String> SCRIPT =
            RedisScript.of(new ClassPathResource("redis/login-grant.lua"), String.class);

    private final StringRedisTemplate redis;
    private final String prefix;
    private final String idleMillis;

    RedisLoginGrantRepository(StringRedisTemplate redis, LoginGrantProperties properties) {
        this.redis = redis;
        this.prefix = "recruit:" + properties.namespace() + ":auth:grant:";
        this.idleMillis = Long.toString(properties.idleTimeout().toMillis());
    }

    @Override
    public void create(LoginGrant grant) {
        execute(grant.sid(), "CREATE", Long.toString(grant.memberId()), idleMillis,
                Long.toString(grant.absoluteExpiresAt().toEpochMilli()), Long.toString(grant.generation()),
                grant.refreshTokenHash());
    }

    @Override
    public void rotate(LoginGrant next, String previousHash) {
        execute(next.sid(), "ROTATE", Long.toString(next.memberId()), idleMillis,
                Long.toString(next.absoluteExpiresAt().toEpochMilli()), Long.toString(next.generation()),
                next.refreshTokenHash(), Long.toString(next.generation() - 1), previousHash);
    }

    @Override
    public void touch(UUID sid, long memberId) {
        execute(sid, "TOUCH", Long.toString(memberId), idleMillis);
    }

    @Override
    public void revoke(UUID sid, long memberId) {
        execute(sid, "REVOKE", Long.toString(memberId));
    }

    private void execute(UUID sid, String... args) {
        String result;
        try {
            result = redis.execute(SCRIPT, List.of(prefix + "{" + sid + "}"), (Object[]) args);
        } catch (DataAccessException ex) {
            // 타임아웃 이후에도 서버에서 교체됐을 수 있으므로 같은 토큰으로 재시도하지 않는다.
            throw new RecruitException(ErrorCode.AUTH_STORE_UNAVAILABLE);
        }
        if ("OK".equals(result)) return;
        if ("INACTIVE".equals(result)) throw new RecruitException(ErrorCode.AUTH_LOGIN_REVOKED);
        if ("REUSED".equals(result)) throw new RecruitException(ErrorCode.AUTH_REFRESH_REUSED);
        throw new RecruitException(ErrorCode.AUTH_STORE_UNAVAILABLE);
    }
}
