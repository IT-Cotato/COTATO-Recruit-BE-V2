package com.cotato.recruit.global.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 모든 에러의 HTTP 상태, 코드, 메시지를 한곳에 모은 enum.
 * 코드는 {@code 도메인-일련번호} 형식이며, 새 도메인은 새 그룹을 추가한다.
 * 예외를 던지거나 응답을 만드는 일은 하지 않는다.
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // COMMON
    COMMON_BAD_REQUEST(HttpStatus.BAD_REQUEST, "COMMON-001", "잘못된 요청입니다."),
    COMMON_INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "COMMON-002", "서버 내부 오류가 발생했습니다."),
    COMMON_NOT_FOUND(HttpStatus.NOT_FOUND, "COMMON-003", "리소스를 찾을 수 없습니다."),
    COMMON_METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "COMMON-004", "지원하지 않는 HTTP 메서드입니다."),

    // AUTH
    AUTH_LOGIN_REQUIRED(HttpStatus.UNAUTHORIZED, "AUTH-001", "로그인이 필요합니다."),
    AUTH_ACCESS_DENIED(HttpStatus.FORBIDDEN, "AUTH-002", "접근 권한이 없습니다."),
    AUTH_ACCOUNT_BLOCKED(HttpStatus.FORBIDDEN, "AUTH-004", "이용이 제한된 계정입니다."),
    AUTH_CSRF_INVALID(HttpStatus.FORBIDDEN, "AUTH-005", "유효한 CSRF 토큰이 필요합니다."),
    AUTH_ACCESS_EXPIRED(HttpStatus.UNAUTHORIZED, "AUTH-006", "Access Token이 만료되었습니다."),
    AUTH_ACCESS_INVALID(HttpStatus.UNAUTHORIZED, "AUTH-007", "유효하지 않은 Access Token입니다."),
    AUTH_REFRESH_INVALID(HttpStatus.UNAUTHORIZED, "AUTH-008", "다시 로그인해야 합니다."),
    AUTH_REFRESH_REUSED(HttpStatus.UNAUTHORIZED, "AUTH-009", "이미 사용한 Refresh Token입니다. 다시 로그인해 주세요."),
    AUTH_LOGIN_REVOKED(HttpStatus.UNAUTHORIZED, "AUTH-010", "종료된 로그인입니다."),
    AUTH_STORE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "AUTH-011", "인증 저장소를 일시적으로 사용할 수 없습니다."),

    // MEMBER
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "MEMBER-001", "회원을 찾을 수 없습니다."),
    MEMBER_SELF_ROLE_CHANGE(HttpStatus.FORBIDDEN, "MEMBER-002", "본인의 권한은 변경할 수 없습니다."),
    MEMBER_MASTER_PROTECTED(HttpStatus.FORBIDDEN, "MEMBER-003", "마스터의 권한은 변경할 수 없습니다."),
    MEMBER_ROLE_CONFLICT(HttpStatus.CONFLICT, "MEMBER-004", "권한이 이미 변경되었습니다. 목록을 다시 조회하세요."),
    MEMBER_BLOCKED_GRANT(HttpStatus.CONFLICT, "MEMBER-005", "이용이 제한된 회원에게 운영진 권한을 부여할 수 없습니다."),

    // RECRUITMENT
    RECRUITMENT_REQUIRED_VALUE(HttpStatus.BAD_REQUEST, "RECRUITMENT-001", "공개에 필요한 항목을 입력해 주세요."),
    RECRUITMENT_INVALID_SCHEDULE(HttpStatus.BAD_REQUEST, "RECRUITMENT-002", "모집 일정을 확인해 주세요."),
    RECRUITMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "RECRUITMENT-003", "모집 공고를 찾을 수 없습니다."),
    RECRUITMENT_NOT_ALLOWED(HttpStatus.CONFLICT, "RECRUITMENT-004", "지금 상태에서는 할 수 없는 작업입니다."),
    RECRUITMENT_CONFLICT(HttpStatus.CONFLICT, "RECRUITMENT-005", "다른 운영진이 먼저 수정했습니다. 다시 불러온 뒤 저장해 주세요."),

    // MAIL
    MAIL_TEMPLATE_NOT_FOUND(HttpStatus.NOT_FOUND, "MAIL-001", "메일 템플릿을 찾을 수 없습니다."),
    MAIL_TEMPLATE_CONFLICT(HttpStatus.CONFLICT, "MAIL-002", "메일 템플릿이 변경됐습니다. 다시 불러온 뒤 저장해 주세요.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
