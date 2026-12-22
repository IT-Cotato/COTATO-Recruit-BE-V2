package com.cotato.recruit.domain.auth.jwt;

enum JwtTokenType {
    ACCESS("at+jwt"),
    REFRESH("rt+jwt");

    final String headerType;

    JwtTokenType(String headerType) {
        this.headerType = headerType;
    }
}
