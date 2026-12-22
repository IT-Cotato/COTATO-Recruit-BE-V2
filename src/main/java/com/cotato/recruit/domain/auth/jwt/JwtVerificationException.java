package com.cotato.recruit.domain.auth.jwt;

/** 토큰 원문 및 라이브러리의 상세 파싱 오류를 호출자에게 전달하지 않는다. */
public final class JwtVerificationException extends RuntimeException {

    public enum Reason { INVALID, EXPIRED }

    private final Reason reason;

    JwtVerificationException(Reason reason) {
        super(reason == Reason.EXPIRED ? "JWT expired" : "Invalid JWT");
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
