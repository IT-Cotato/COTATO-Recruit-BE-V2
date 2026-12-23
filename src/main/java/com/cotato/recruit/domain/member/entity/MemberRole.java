package com.cotato.recruit.domain.member.entity;

import java.util.Set;

public enum MemberRole {
    MEMBER, ADMIN, MASTER;

    public static final Set<MemberRole> OPERATORS = Set.of(ADMIN, MASTER);
}
