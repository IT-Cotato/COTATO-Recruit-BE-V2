package com.cotato.recruit.api.admin.mail.controller;

import com.cotato.recruit.api.admin.mail.dto.MailTemplateListResponse;
import com.cotato.recruit.api.admin.mail.dto.MailTemplateResponse;
import com.cotato.recruit.api.admin.mail.dto.SaveMailTemplateRequest;
import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.mail.service.MailTemplateService;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.global.common.response.ApiResponse;
import com.cotato.recruit.global.common.response.ErrorResponse;
import com.cotato.recruit.global.common.response.ResponseUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/mail-templates")
@RequiredArgsConstructor
@Tag(name = "메일 템플릿")
@SecurityRequirement(name = "sessionCookie")
@ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "COMMON-001 · 잘못된 요청",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                description = "AUTH-002 · 운영진 권한 필요, AUTH-004 · 이용 제한, AUTH-005 · 변경 요청의 CSRF 오류",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
})
public class AdminMailTemplateController {

    private static final String CSRF_DESCRIPTION = "GET /api/auth/csrf로 조회한 data.token";
    private final MailTemplateService templates;
    private final MemberLoginService members;

    @Operation(summary = "메일 템플릿 목록", operationId = "listMailTemplates",
            description = "활성 ADMIN 또는 MASTER가 조회한다. 최근 등록한 템플릿부터 반환한다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "템플릿 목록",
            useReturnTypeSchema = true)
    @GetMapping
    public ResponseEntity<ApiResponse<MailTemplateListResponse>> list(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @Parameter(description = "0부터 시작하는 페이지 번호") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "페이지 크기(1~100)") @RequestParam(defaultValue = "20") int size) {
        return ResponseUtils.ok(MailTemplateListResponse.from(templates.list(actor(principal), page, size)));
    }

    @Operation(summary = "메일 템플릿 상세", operationId = "getMailTemplate")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "본문이 포함된 템플릿",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "MAIL-001 · 없는 템플릿",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{templateId}")
    public ResponseEntity<ApiResponse<MailTemplateResponse>> detail(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal, @PathVariable long templateId) {
        return ResponseUtils.ok(MailTemplateResponse.from(templates.detail(actor(principal), templateId)));
    }

    @Operation(summary = "메일 템플릿 등록", operationId = "createMailTemplate",
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = CSRF_DESCRIPTION, schema = @Schema(type = "string")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "등록한 템플릿",
            useReturnTypeSchema = true)
    @PostMapping
    public ResponseEntity<ApiResponse<MailTemplateResponse>> create(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @Valid @RequestBody SaveMailTemplateRequest request) {
        return ResponseUtils.created(MailTemplateResponse.from(templates.create(actor(principal), request.toContent())));
    }

    @Operation(summary = "메일 템플릿 수정", operationId = "updateMailTemplate",
            description = "조회 때 받은 version을 포함한, 변경 후 템플릿 전체를 보낸다.",
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = CSRF_DESCRIPTION, schema = @Schema(type = "string")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "수정한 템플릿",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "MAIL-001 · 없는 템플릿",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "MAIL-002 · 버전 충돌",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/{templateId}")
    public ResponseEntity<ApiResponse<MailTemplateResponse>> update(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal, @PathVariable long templateId,
            @Valid @RequestBody SaveMailTemplateRequest request) {
        return ResponseUtils.ok(MailTemplateResponse.from(
                templates.update(actor(principal), templateId, request.version(), request.toContent())));
    }

    @Operation(summary = "메일 템플릿 복제", operationId = "duplicateMailTemplate",
            description = "이름 끝에 ' 사본'을 붙여 새 템플릿을 생성한다.",
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = CSRF_DESCRIPTION, schema = @Schema(type = "string")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "복제한 템플릿",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "MAIL-001 · 없는 템플릿",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/{templateId}/duplicate")
    public ResponseEntity<ApiResponse<MailTemplateResponse>> duplicate(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal, @PathVariable long templateId) {
        return ResponseUtils.created(MailTemplateResponse.from(templates.duplicate(actor(principal), templateId)));
    }

    @Operation(summary = "메일 템플릿 삭제", operationId = "deleteMailTemplate",
            description = "예약·발송 내역에 저장된 템플릿 이름과 보낸 내용은 유지한다.",
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = CSRF_DESCRIPTION, schema = @Schema(type = "string")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "템플릿 삭제 완료",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "MAIL-001 · 없는 템플릿",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/{templateId}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal, @PathVariable long templateId) {
        templates.delete(actor(principal), templateId);
        return ResponseUtils.ok(null);
    }

    private Member actor(MemberPrincipal principal) {
        return principal.currentMember().orElseGet(() -> members.currentMember(principal.memberId()));
    }
}
