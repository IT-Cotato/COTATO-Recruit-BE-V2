package com.cotato.recruit.api.admin.recruitment.controller;

import com.cotato.recruit.api.admin.recruitment.dto.CreateRecruitmentRequest;
import com.cotato.recruit.api.admin.recruitment.dto.CreateRecruitmentResponse;
import com.cotato.recruit.api.admin.recruitment.dto.RecruitmentDetailResponse;
import com.cotato.recruit.api.admin.recruitment.dto.RecruitmentListResponse;
import com.cotato.recruit.api.admin.recruitment.dto.UpdateRecruitmentRequest;
import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.domain.recruitment.enums.Part;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentStatus;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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
            @RequestParam(required = false) RecruitmentStatus status,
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

    @Operation(tags = "모집 공고 관리", summary = "모집 공고 수정", operationId = "updateRecruitment",
            description = """
                    활성 ADMIN과 MASTER가 공고의 전체 값을 고친다. version은 상세 조회에서 받은 값을 보낸다.
                    공개한 공고는 기수, 지원 파트, 모집 구분을 바꿀 수 없고 DRAFT로 되돌릴 수 없다.
                    공개할 때의 검사는 등록과 같다. 이미 공개한 공고는 접수 마감을 바꿀 때만 마감이 현재 이후인지 확인한다.
                    조기 마감한 공고는 수정해도 계속 마감이다.
                    """, security = @SecurityRequirement(name = "sessionCookie"),
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = "로그인 후 GET /api/auth/csrf에서 받은 data.token", schema = @Schema(type = "string")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "수정한 공고",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON-001 입력 오류, RECRUITMENT-001 필수 항목 누락, RECRUITMENT-002 일정 순서 오류",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
            description = "AUTH-002 권한 부족, AUTH-004 이용 제한, AUTH-005 CSRF 오류",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
            description = "RECRUITMENT-003 · 없는 공고",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
            description = "RECRUITMENT-004 바꿀 수 없는 항목, RECRUITMENT-005 다른 운영진이 먼저 수정",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/{recruitmentId}")
    public ResponseEntity<ApiResponse<RecruitmentDetailResponse>> update(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @PathVariable long recruitmentId, @Valid @RequestBody UpdateRecruitmentRequest request) {
        var actor = currentMember(principal);
        recruitments.update(actor, recruitmentId, request.version(), request.toDetails(), request.publishStatus());
        return current(actor, recruitmentId);
    }

    @Operation(tags = "모집 공고 관리", summary = "모집 공고 삭제", operationId = "deleteRecruitment",
            description = """
                    활성 ADMIN과 MASTER가 공고를 삭제한다. 되돌리는 API는 없다.
                    목록과 상세에서 사라지며 제출된 지원서는 보관한다. 확인 팝업의 지원자 수는 상세의 applicantCount를 쓴다.
                    """, security = @SecurityRequirement(name = "sessionCookie"),
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = "로그인 후 GET /api/auth/csrf에서 받은 data.token", schema = @Schema(type = "string")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "삭제 완료. data는 없다.",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON-001 잘못된 공고 ID",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
            description = "AUTH-002 권한 부족, AUTH-004 이용 제한, AUTH-005 CSRF 오류",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
            description = "RECRUITMENT-003 · 없는 공고",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/{recruitmentId}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @PathVariable long recruitmentId) {
        recruitments.delete(currentMember(principal), recruitmentId);
        return ResponseUtils.ok(null);
    }

    @Operation(tags = "모집 공고 관리", summary = "모집 공고 조기 마감", operationId = "closeRecruitment",
            description = """
                    활성 ADMIN과 MASTER가 모집 중인 공고를 즉시 마감한다.
                    """, security = @SecurityRequirement(name = "sessionCookie"),
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = "로그인 후 GET /api/auth/csrf에서 받은 data.token", schema = @Schema(type = "string")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "마감한 공고",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON-001 잘못된 공고 ID",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
            description = "AUTH-002 권한 부족, AUTH-004 이용 제한, AUTH-005 CSRF 오류",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
            description = "RECRUITMENT-003 · 없는 공고",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
            description = "RECRUITMENT-004 모집 중이 아님",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/{recruitmentId}/close")
    public ResponseEntity<ApiResponse<RecruitmentDetailResponse>> close(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @PathVariable long recruitmentId) {
        var actor = currentMember(principal);
        recruitments.closeEarly(actor, recruitmentId);
        return current(actor, recruitmentId);
    }

    @Operation(tags = "모집 공고 관리", summary = "조기 마감한 공고 다시 모집", operationId = "reopenRecruitment",
            description = """
                    활성 ADMIN과 MASTER가 조기 마감을 취소한다. 서류 접수 마감 전이어야 한다.
                    """, security = @SecurityRequirement(name = "sessionCookie"),
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = "로그인 후 GET /api/auth/csrf에서 받은 data.token", schema = @Schema(type = "string")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "다시 모집하는 공고",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON-001 잘못된 공고 ID",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
            description = "AUTH-002 권한 부족, AUTH-004 이용 제한, AUTH-005 CSRF 오류",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
            description = "RECRUITMENT-003 · 없는 공고",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
            description = "RECRUITMENT-004 조기 마감이 아니거나 접수 마감이 지남",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/{recruitmentId}/reopen")
    public ResponseEntity<ApiResponse<RecruitmentDetailResponse>> reopen(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @PathVariable long recruitmentId) {
        var actor = currentMember(principal);
        recruitments.reopen(actor, recruitmentId);
        return current(actor, recruitmentId);
    }

    // 바꾼 뒤의 상태와 새 version 을 화면이 다시 조회하지 않고 쓸 수 있게 돌려준다.
    private ResponseEntity<ApiResponse<RecruitmentDetailResponse>> current(Member actor, long recruitmentId) {
        return ResponseUtils.ok(RecruitmentDetailResponse.from(recruitmentQueries.detail(actor, recruitmentId)));
    }

    private Member currentMember(MemberPrincipal principal) {
        return principal.currentMember().orElseGet(() -> memberLoginService.currentMember(principal.memberId()));
    }
}
