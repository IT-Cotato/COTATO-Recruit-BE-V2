package com.cotato.recruit.api.content.controller;

import com.cotato.recruit.api.content.dto.PublicFaqCategoryResponse;
import com.cotato.recruit.domain.content.service.FaqQueryService;
import com.cotato.recruit.global.common.response.ApiResponse;
import com.cotato.recruit.global.common.response.ResponseUtils;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/faqs")
@RequiredArgsConstructor
public class FaqController {

    private final FaqQueryService queries;

    @Operation(tags = "FAQ", summary = "공개 FAQ 목록 조회", operationId = "listPublicFaqs",
            description = """
                    로그인 없이 조회할 수 있다. 관리자가 저장한 구분 이름·내용·순서를 그대로 반환한다.
                    FAQ가 없는 구분은 제외하고, 전체 FAQ가 없으면 빈 배열을 반환한다.
                    답변은 줄바꿈을 포함하는 일반 텍스트다. 화면은 첫 구분을 기본 선택한다.
                    """)
    @GetMapping
    public ResponseEntity<ApiResponse<List<PublicFaqCategoryResponse>>> list() {
        return ResponseUtils.ok(queries.list().stream().map(PublicFaqCategoryResponse::from).toList());
    }
}
