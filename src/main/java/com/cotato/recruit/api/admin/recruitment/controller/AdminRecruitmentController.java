package com.cotato.recruit.api.admin.recruitment.controller;

import com.cotato.recruit.api.admin.recruitment.dto.CreateRecruitmentRequest;
import com.cotato.recruit.api.admin.recruitment.dto.CreateRecruitmentResponse;
import com.cotato.recruit.api.admin.recruitment.dto.RecruitmentDetailResponse;
import com.cotato.recruit.api.admin.recruitment.dto.RecruitmentListResponse;
import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.domain.recruitment.entity.Part;
import com.cotato.recruit.domain.recruitment.entity.Recruitment;
import com.cotato.recruit.domain.recruitment.service.RecruitmentQueryService;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 운영진의 모집 공고 관리 API. 요청을 서비스 입력으로 바꾸기만 하고 업무 규칙은 갖지 않는다. */
@RestController
@RequestMapping("/api/admin/recruitments")
@RequiredArgsConstructor
public class AdminRecruitmentController {

    private final RecruitmentService recruitments;
    private final MemberLoginService memberLoginService;
    private final RecruitmentQueryService recruitmentQueries;

    @Operation(tags = "모집 공고 관리", summary = "모집 공고 목록 조회 및 상태별 집계", operationId = "listRecruitments",
            description = """
                    활성 ADMIN과 MASTER만 조회한다. 지정한 조건을 모두 만족하는 공고를 파트 순, 같은 파트는 등록 순으로 반환한다.
                    페이지를 나누지 않는다. 집계는 검색·필터와 무관하며 삭제한 공고는 제외한다.
                    추가 모집 안내에는 generation과 part 조건을 함께 사용한다.
                    """, security = @SecurityRequirement(name = "sessionCookie"))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "전체 집계와 조건에 맞는 공고",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "COMMON-001 · 잘못된 조회 조건",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
            description = "AUTH-002 · 운영진 권한 필요, AUTH-004 · 이용 제한",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public ResponseEntity<ApiResponse<RecruitmentListResponse>> list(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @Parameter(description = "지원 파트") @RequestParam(required = false) Part part,
            @Parameter(description = "DRAFT 임시저장, SCHEDULED 모집 예정, OPEN 모집 중, CLOSED 모집 마감")
            @RequestParam(required = false) Recruitment.RecruitmentStatus status,
            @Parameter(description = "기수") @RequestParam(required = false) Integer generation,
            @Parameter(description = "공고 제목 부분 검색. 대소문자를 구분하지 않는다.")
            @RequestParam(defaultValue = "") String keyword) {
        var condition = new RecruitmentQueryService.Condition(part, status, generation, keyword);
        var result = recruitmentQueries.list(currentMember(principal), condition);
        return ResponseUtils.ok(RecruitmentListResponse.from(result));
    }

    @Operation(tags = "모집 공고 관리", summary = "모집 공고 상세 조회", operationId = "getRecruitment",
            description = """
                    활성 ADMIN과 MASTER만 조회한다. 수정 화면에 채울 입력값과 조회 시점의 모집 상태를 반환한다.
                    임시저장 공고는 입력값이 비어 있을 수 있다. 삭제한 공고는 없는 공고로 처리한다.
                    """, security = @SecurityRequirement(name = "sessionCookie"))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "공고 상세",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "COMMON-001 · 잘못된 공고 ID",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
            description = "AUTH-002 · 운영진 권한 필요, AUTH-004 · 이용 제한",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
            description = "RECRUITMENT-003 · 없는 공고",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{recruitmentId}")
    public ResponseEntity<ApiResponse<RecruitmentDetailResponse>> detail(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @PathVariable long recruitmentId) {
        var view = recruitmentQueries.detail(currentMember(principal), recruitmentId);
        return ResponseUtils.ok(RecruitmentDetailResponse.from(view));
    }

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
