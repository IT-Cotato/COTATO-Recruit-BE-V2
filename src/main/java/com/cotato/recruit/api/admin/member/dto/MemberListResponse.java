package com.cotato.recruit.api.admin.member.dto;

import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.repository.MemberListRepository;
import com.cotato.recruit.domain.member.service.MemberListService;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

public record MemberListResponse(
        @Schema(description = "전체 회원 기준 totalCount, adminCount(마스터 포함), memberCount")
        MemberListService.Summary summary,
        List<Item> content,
        int page,
        int size,
        @Schema(description = "검색·권한 필터에 일치하는 회원 수") long totalElements,
        @Schema(description = "검색·권한 필터 적용 후 전체 페이지 수") int totalPages
) {
    @Schema(name = "AdminMemberListItem")
    public record Item(
            @Schema(description = "문자열 회원 ID", example = "42") String memberId,
            @Schema(description = "Google 표시 이름", types = {"string", "null"}) String displayName,
            String email,
            @Schema(description = "가입 일시(UTC)", example = "2026-01-02T03:04:05.123456Z") OffsetDateTime createdAt,
            @Schema(description = "실제 권한. 마스터는 MASTER로 표시한다.") MemberRole role,
            @Schema(description = "권한 변경 요청의 expectedRoleVersion으로 전달하는 값", minimum = "0") long roleVersion
    ) {
        static Item from(MemberListRepository.Row row) {
            return new Item(row.getId().toString(), row.getDisplayName(), row.getEmail(),
                    row.getCreatedAt().atOffset(ZoneOffset.UTC), row.getRole(), row.getRoleVersion());
        }
    }

    public static MemberListResponse from(MemberListService.Result result) {
        var page = result.page();
        return new MemberListResponse(result.summary(), page.getContent().stream().map(Item::from).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }
}
