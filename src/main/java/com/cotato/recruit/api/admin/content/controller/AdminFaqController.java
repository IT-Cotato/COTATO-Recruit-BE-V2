package com.cotato.recruit.api.admin.content.controller;

import com.cotato.recruit.api.admin.content.dto.FaqCategoryResponse;
import com.cotato.recruit.api.admin.content.dto.FaqResponse;
import com.cotato.recruit.api.admin.content.dto.SaveFaqCategoriesRequest;
import com.cotato.recruit.api.admin.content.dto.SaveFaqsRequest;
import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.content.service.FaqManagementService;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.global.common.response.ApiResponse;
import com.cotato.recruit.global.common.response.ErrorResponse;
import com.cotato.recruit.global.common.response.ResponseUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/faq-categories")
@RequiredArgsConstructor
@SecurityRequirement(name = "sessionCookie")
@ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                description = "COMMON-001 입력 오류, FAQ-002 중복 ID 또는 잘못된 소속",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "로그인 필요",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                description = "AUTH-002 권한 부족, AUTH-004 이용 제한, AUTH-005 CSRF 오류",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "FAQ-001 구분 없음",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "FAQ-003 구분 이름 중복",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
})
public class AdminFaqController {

    private final FaqManagementService management;
    private final MemberLoginService memberLoginService;

    @Operation(tags = "FAQ 관리", summary = "구분 목록과 FAQ 개수 조회", operationId = "listAdminFaqCategories",
            description = "활성 운영진·마스터만 조회한다. 빈 구분도 포함하며 표시 순서대로 반환한다.")
    @GetMapping
    public ResponseEntity<ApiResponse<List<FaqCategoryResponse>>> categories(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal) {
        return ResponseUtils.ok(management.listCategories(currentMember(principal)).stream()
                .map(FaqCategoryResponse::from).toList());
    }

    @Operation(tags = "FAQ 관리", summary = "구분 전체 일괄 저장", operationId = "saveAdminFaqCategories",
            description = """
                    활성 운영진·마스터만 저장한다. 배열 순서가 표시 순서이며 ID가 null이면 새 구분이다.
                    요청에서 빠진 기존 구분과 그 FAQ는 삭제된다. 빈 배열은 전체 삭제다.
                    구분 편집 팝업의 저장 버튼에서 호출하며 변경 전체가 함께 성공하거나 롤백된다.
                    구분 이름은 DB 정렬 규칙상 중복될 수 없다. 이름 교환도 지원한다.
                    """,
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = "GET /api/auth/csrf에서 받은 data.token", schema = @Schema(type = "string")))
    @PutMapping
    public ResponseEntity<ApiResponse<List<FaqCategoryResponse>>> saveCategories(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @Valid @RequestBody SaveFaqCategoriesRequest request) {
        return ResponseUtils.ok(management.saveCategories(currentMember(principal), request.toInputs()).stream()
                .map(FaqCategoryResponse::from).toList());
    }

    @Operation(tags = "FAQ 관리", summary = "선택한 구분의 FAQ 조회", operationId = "listAdminFaqs",
            description = "활성 운영진·마스터만 조회한다. 표시 순서대로 반환하며 FAQ가 없으면 빈 배열이다.")
    @GetMapping("/{categoryId}/faqs")
    public ResponseEntity<ApiResponse<List<FaqResponse>>> faqs(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @Parameter(description = "구분 ID", example = "1") @PathVariable long categoryId) {
        return ResponseUtils.ok(management.listFaqs(currentMember(principal), categoryId).stream()
                .map(FaqResponse::from).toList());
    }

    @Operation(tags = "FAQ 관리", summary = "선택한 구분의 FAQ 전체 일괄 저장", operationId = "saveAdminFaqs",
            description = """
                    활성 운영진·마스터만 저장한다. 변경사항 저장 버튼에서 해당 구분의 최종 목록 전체를 보낸다.
                    ID가 null이면 새 FAQ다. 요청에서 빠진 기존 FAQ는 삭제하며 빈 배열은 해당 구분 FAQ 전체 삭제다.
                    다른 구분의 FAQ ID나 중복 ID는 허용하지 않는다. 구분 변경은 불가하다.
                    질문 80자, 답변 1,000자 이내이며 답변은 줄바꿈을 보존하는 일반 텍스트다.
                    배열 순서가 표시 순서이며 변경 전체가 함께 성공하거나 롤백된다.
                    """,
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = "GET /api/auth/csrf에서 받은 data.token", schema = @Schema(type = "string")))
    @PutMapping("/{categoryId}/faqs")
    public ResponseEntity<ApiResponse<List<FaqResponse>>> saveFaqs(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @Parameter(description = "구분 ID", example = "1") @PathVariable long categoryId,
            @Valid @RequestBody SaveFaqsRequest request) {
        return ResponseUtils.ok(management.saveFaqs(currentMember(principal), categoryId, request.toInputs()).stream()
                .map(FaqResponse::from).toList());
    }

    private Member currentMember(MemberPrincipal principal) {
        return principal.currentMember().orElseGet(() -> memberLoginService.currentMember(principal.memberId()));
    }
}
