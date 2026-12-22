package com.cotato.recruit.domain.auth.token;

import java.util.UUID;

interface LoginGrantRepository {

    void create(LoginGrant grant);

    /** 이전 세대 및 해시를 대조하고 한 번만 교체한다. 재사용이 확인되면 해당 로그인을 폐기한다. */
    void rotate(LoginGrant next, String previousHash);

    void touch(UUID sid, long memberId);

    void revoke(UUID sid, long memberId);
}
