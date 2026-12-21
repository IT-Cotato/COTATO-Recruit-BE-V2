package com.cotato.recruit.domain.member.service;

/** Google OIDC 검증을 통과한 정보만 전달한다. Google sub를 정규화하지 않는다. */
public record GoogleProfile(String subject, String email, String displayName) {

    public GoogleProfile {
        if (subject == null || subject.isBlank() || subject.length() > 255
                || subject.chars().anyMatch(c -> c > 127)
                || email == null || email.isBlank() || email.length() > 320) {
            throw new IllegalArgumentException("Invalid Google profile");
        }
        if (displayName != null && displayName.codePointCount(0, displayName.length()) > 255) {
            displayName = displayName.substring(0, displayName.offsetByCodePoints(0, 255));
        }
    }
}
