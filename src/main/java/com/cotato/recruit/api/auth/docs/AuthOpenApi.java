package com.cotato.recruit.api.auth.docs;

import com.cotato.recruit.api.auth.dto.LogoutResponse;
import com.cotato.recruit.domain.auth.LoginRedirectPolicy;
import com.cotato.recruit.global.common.response.ErrorResponse;
import com.cotato.recruit.global.exception.ErrorCode;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.parameters.QueryParameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.utils.SpringDocAnnotationsUtils;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/** 활성 인증 방식에 맞게 필터 경로와 API 보안 요구사항을 문서화한다. */
@Component
@RequiredArgsConstructor
public class AuthOpenApi implements OpenApiCustomizer {

    private static final String LOGIN = "/oauth2/authorization/google";
    private static final String CALLBACK = "/login/oauth2/code/google";
    private static final String LOGOUT = "/api/auth/logout";
    private static final String REFRESH = "/api/auth/refresh";
    private static final String ME = "/api/auth/me";
    private static final String ADMIN_MEMBERS = "/api/admin/members";
    private static final String MEMBER_ROLE = ADMIN_MEMBERS + "/{memberId}/role";
    private static final String ROLE_HISTORIES = ADMIN_MEMBERS + "/role-histories";
    private static final String ADMIN_RECRUITMENTS = "/api/admin/recruitments";
    private static final String ADMIN_RECRUITMENT = ADMIN_RECRUITMENTS + "/{recruitmentId}";
    private static final String RECRUITMENT_CLOSE = ADMIN_RECRUITMENT + "/close";
    private static final String RECRUITMENT_REOPEN = ADMIN_RECRUITMENT + "/reopen";
    private static final String MAIL_TEMPLATES = "/api/admin/mail-templates";
    private static final String MAIL_TEMPLATE = MAIL_TEMPLATES + "/{templateId}";
    private static final String MAIL_TEMPLATE_DUPLICATE = MAIL_TEMPLATE + "/duplicate";
    private static final String MAIL_RECIPIENT_PREVIEW = "/api/admin/mails/recipients/preview";
    private final LoginRedirectPolicy redirectPolicy;

    @Override
    public void customise(OpenAPI api) {
        api.path(LOGIN, new PathItem().get(login(api)));
        boolean jwt = usesBearer(api);
        api.path(CALLBACK, new PathItem().get(callback(jwt)));
        if (jwt) {
            cookieOperation(api, REFRESH);
            cookieOperation(api, LOGOUT);
            customiseMember(api);
        } else {
            api.path(LOGOUT, new PathItem().post(logout(api)));
        }
    }

    public void customiseMember(OpenAPI api) {
        if (!usesBearer(api)) return;
        for (String path : List.of(ME, ADMIN_MEMBERS, MEMBER_ROLE, ROLE_HISTORIES, ADMIN_RECRUITMENTS,
                ADMIN_RECRUITMENT, RECRUITMENT_CLOSE, RECRUITMENT_REOPEN,
                MAIL_TEMPLATES, MAIL_TEMPLATE, MAIL_TEMPLATE_DUPLICATE, MAIL_RECIPIENT_PREVIEW)) {
            if (!api.getPaths().containsKey(path)) continue;
            api.getPaths().get(path).readOperationsMap()
                    .forEach((method, operation) -> bearer(api, path, method.name(), operation));
        }
    }

    private void bearer(OpenAPI api, String path, String method, Operation operation) {
        operation.setSecurity(List.of(new SecurityRequirement().addList("bearerAuth")));
        if (ME.equals(path)) {
            operation.setDescription("Bearer Access Token으로 현재 로그인과 회원 상태를 확인한다. AUTH-006일 때만 한 번 재발급한다.");
        }
        operation.getResponses().get("401")
                .setDescription("AUTH-001 로그인 필요, AUTH-006 만료, AUTH-007 무효, AUTH-010 종료");
        operation.getResponses().addApiResponse("503", error(api, ErrorCode.AUTH_STORE_UNAVAILABLE, method, path));
    }

    private boolean usesBearer(OpenAPI api) {
        return api.getComponents().getSecuritySchemes().containsKey("bearerAuth");
    }

    private void cookieOperation(OpenAPI api, String path) {
        var operation = api.getPaths().get(path).getPost();
        operation.setSecurity(List.of(new SecurityRequirement().addList("refreshCookie")));
        operation.addParametersItem(new HeaderParameter().name("X-CSRF-TOKEN").required(true)
                .description("로그인 후 GET /api/auth/csrf에서 받은 data.token").schema(new StringSchema()));
        var invalid = error(api, ErrorCode.AUTH_REFRESH_INVALID, "POST", path);
        var forbidden = error(api, ErrorCode.AUTH_CSRF_INVALID, "POST", path);
        if (REFRESH.equals(path)) {
            invalid.setDescription("AUTH-001 회원 없음, AUTH-008 무효·만료, AUTH-009 재사용, AUTH-010 종료");
            forbidden.setDescription("AUTH-004 계정 차단, AUTH-005 CSRF 검증 실패");
        }
        operation.getResponses().addApiResponse("401", invalid).addApiResponse("403", forbidden)
                .addApiResponse("503", error(api, ErrorCode.AUTH_STORE_UNAVAILABLE, "POST", path));
    }

    private Operation login(OpenAPI api) {
        var clients = redirectPolicy.allowedClients();
        var client = new StringSchema();
        client.setEnum(clients);
        client.setDefault("web");
        String localLink = clients.contains("local")
                ? "[로컬 HTTPS로 복귀하기](/oauth2/authorization/google?client=local&returnTo=/mypage)" : "";
        return operation("startGoogleLogin", "Google 로그인 시작")
                .description("""
                        로그인 버튼에서 브라우저 전체 페이지를 이 주소로 이동한다.
                        [브라우저에서 시작하기](/oauth2/authorization/google?returnTo=/)
                        %s

                        허용되지 않은 환경·경로 또는 중복된 client·returnTo는 Google 이동 전에 400으로 거부한다.
                        인증 요청은 5분 동안 유효하며 같은 세션에서 마지막 요청만 유지한다.
                        Swagger의 Try it out 또는 fetch로 Google 계정 선택 화면을 열 수 없다.
                        """.formatted(localLink))
                .addParametersItem(new QueryParameter().name("returnTo")
                        .description("성공 후 프론트 경로. /, /recruitments, /mypage, /admin 및 해당 하위 경로만 허용한다.")
                        .schema(new StringSchema()._default("/")).example("/mypage"))
                .addParametersItem(new QueryParameter().name("client")
                        .description("복귀 환경을 선택한다. 생략하면 web으로 복귀하며 URL을 직접 지정할 수 없다.")
                        .schema(client))
                .responses(new ApiResponses()
                        .addApiResponse("302", redirect("Google 계정 선택 화면으로 이동"))
                        .addApiResponse("400", error(api, ErrorCode.COMMON_BAD_REQUEST, "GET", LOGIN)));
    }

    private Operation callback(boolean jwt) {
        return operation("googleCallback", "Google 인증 콜백 · 자동 호출")
                .description("""
                        Google이 브라우저를 통해 호출한다. 프론트엔드에서 직접 호출하지 않는다.
                        %s
                        첫 가입 권한은 MEMBER다.

                        로그인 시작 시 저장한 환경을 사용한다. 콜백의 client·returnTo는 무시한다.
                        실패 시 해당 환경의 `/login?authError=코드`로 이동한다.
                        유효한 인증 요청이 없으면 기본 프론트(web)로 복귀한다.

                        * OAUTH-001 — 사용자 취소
                        * OAUTH-002 — 요청 불일치·만료·재사용 또는 복귀 환경 비활성화
                        * OAUTH-003 — Google 인증 정보 검증 실패
                        * AUTH-004 — 이용 제한 계정
                        * COMMON-005 — 일시적인 인증 처리 오류
                        """.formatted(jwt
                        ? "HttpOnly Refresh 쿠키 발급 후 returnTo로 이동한다. 저장소 장애 시 AUTH-011로 복귀한다."
                        : "회원과 세션을 저장하고 프론트의 returnTo로 이동한다."))
                .addParametersItem(new QueryParameter().name("state").required(true)
                        .description("로그인 시작 시 발급한 요청 식별값").schema(new StringSchema()))
                .addParametersItem(new QueryParameter().name("code")
                        .description("승인 시 Google에서 전달하는 일회용 인가 코드").schema(new StringSchema()))
                .addParametersItem(new QueryParameter().name("error")
                        .description("거절 시 code 대신 전달되는 오류").schema(new StringSchema()))
                .responses(new ApiResponses().addApiResponse("302", redirect("프론트 성공 또는 오류 화면으로 이동")));
    }

    private Operation logout(OpenAPI api) {
        var result = new ParameterizedTypeReference<com.cotato.recruit.global.common.response.ApiResponse<LogoutResponse>>() {};
        return operation("logout", "로그아웃")
                .description("현재 리쿠르팅 세션만 종료한다. 성공하면 회원 정보와 CSRF 토큰을 클라이언트에서 지운다.")
                .addParametersItem(new HeaderParameter().name("X-CSRF-TOKEN").required(true)
                        .description("같은 세션에서 GET /api/auth/csrf로 조회한 data.token").schema(new StringSchema()))
                .responses(new ApiResponses()
                        .addApiResponse("200", json(api, "세션 종료", result.getType(), null))
                        .addApiResponse("403", error(api, ErrorCode.AUTH_CSRF_INVALID, "POST", LOGOUT)));
    }

    private Operation operation(String id, String summary) {
        return new Operation().operationId(id).summary(summary).addTagsItem("인증");
    }

    private ApiResponse redirect(String description) {
        return new ApiResponse().description(description)
                .addHeaderObject("Location", new Header().description("이동할 URL").schema(new StringSchema().format("uri")));
    }

    private ApiResponse error(OpenAPI api, ErrorCode error, String method, String path) {
        return json(api, error.getCode() + " · " + error.getMessage(), ErrorResponse.class, Map.of(
                "success", false, "status", error.getHttpStatus().value(), "code", error.getCode(),
                "message", error.getMessage(), "method", method, "path", path, "timestamp", "2026-10-01 09:00:00"));
    }

    private ApiResponse json(OpenAPI api, String description, Type type, Object example) {
        var schema = SpringDocAnnotationsUtils.extractSchema(api.getComponents(), type, null, null, api.getSpecVersion());
        var content = new Content().addMediaType("application/json", new MediaType().schema(schema).example(example));
        return new ApiResponse().description(description).content(content);
    }
}
