package com.cotato.recruit.api.admin.recruitment.controller;

import com.cotato.recruit.api.admin.recruitment.dto.CreateRecruitmentRequest;
import com.cotato.recruit.api.admin.recruitment.dto.CreateRecruitmentResponse;
import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.domain.recruitment.service.RecruitmentService;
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

/** 운영진의 모집 공고 관리 API. 요청을 서비스 입력으로 바꾸기만 하고 업무 규칙은 갖지 않는다. */
@RestController
@RequestMapping("/api/admin/recruitments")
@RequiredArgsConstructor
public class AdminRecruitmentController {

    private final RecruitmentService recruitments;
    private final MemberLoginService memberLoginService;

    @Operation(tags = "모집 공고 관리", summary = "모집 공고 등록 및 임시저장", operationId = "createRecruitment",
            description = """
                    활성 ADMIN과 MASTER가 공고를 만든다.
                    publishStatus가 PUBLISHED면 모든 항목이 필수이고 일정 순서를 검사한다.
                    접수 시작 < 접수 마감 < 서류 발표 < 면접 시작 ≤ 면접 종료 < 최종 발표이며 접수 마감은 현재 이후여야 한다.
                    면접 날짜와 발표 일시는 한국 날짜로 비교한다.
                    DRAFT면 비어 있는 항목을 허용하고 길이 제한만 검사한다.
                    """, security = @SecurityRequirement(name = "sessionCookie"),
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = "로그인 후 GET /api/auth/csrf에서 받은 data.token", schema = @Schema(type = "string")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "저장한 공고",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON-001 입력 오류, RECRUITMENT-001 필수 항목 누락, RECRUITMENT-002 일정 순서 오류",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
            description = "AUTH-002 권한 부족, AUTH-004 이용 제한, AUTH-005 CSRF 오류",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping
    public ResponseEntity<ApiResponse<CreateRecruitmentResponse>> create(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @Valid @RequestBody CreateRecruitmentRequest request) {
        var recruitment = recruitments.create(currentMember(principal), request.toDetails(), request.publishStatus());
        return ResponseUtils.created(CreateRecruitmentResponse.from(recruitment));
    }

    private Member currentMember(MemberPrincipal principal) {
        return principal.currentMember().orElseGet(() -> memberLoginService.currentMember(principal.memberId()));
    }
}
