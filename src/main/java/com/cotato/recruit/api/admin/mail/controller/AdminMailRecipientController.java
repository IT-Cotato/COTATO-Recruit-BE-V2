package com.cotato.recruit.api.admin.mail.controller;

import com.cotato.recruit.api.admin.mail.dto.MailRecipientPreviewResponse;
import com.cotato.recruit.api.admin.mail.dto.PreviewMailRecipientsRequest;
import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.mail.service.MailRecipientPreviewService;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.global.common.response.ApiResponse;
import com.cotato.recruit.global.common.response.ErrorResponse;
import com.cotato.recruit.global.common.response.ResponseUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/mails/recipients")
@RequiredArgsConstructor
public class AdminMailRecipientController {

    private final MailRecipientPreviewService recipients;
    private final MemberLoginService members;

    @Operation(tags = "메일 수신자", summary = "직접 입력 수신자 미리보기", operationId = "previewMailRecipients",
            description = """
                    활성 ADMIN 또는 MASTER가 직접 입력한 주소를 미리 본다. 앞뒤 공백을 제거하고 대소문자를 무시해
                    중복과 제외 대상을 확인한다. 형식이 잘못된 직접 입력의 위치를 응답에 포함한다.
                    메일과 수신자 목록을 저장하거나 발송하지 않는다.
                    """, security = @SecurityRequirement(name = "sessionCookie"),
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = "GET /api/auth/csrf로 조회한 data.token", schema = @Schema(type = "string")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "직접 입력 대상과 집계",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON-001 · 입력 범위 또는 제외 주소 형식 오류",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
            description = "AUTH-002 · 운영진 권한 필요, AUTH-004 · 이용 제한, AUTH-005 · CSRF 오류",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/preview")
    public ResponseEntity<ApiResponse<MailRecipientPreviewResponse>> preview(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @Valid @RequestBody PreviewMailRecipientsRequest request) {
        var actor = principal.currentMember().orElseGet(() -> members.currentMember(principal.memberId()));
        return ResponseUtils.ok(MailRecipientPreviewResponse.from(
                recipients.preview(actor, request.directEmails(), request.excludedEmails())));
    }
}
