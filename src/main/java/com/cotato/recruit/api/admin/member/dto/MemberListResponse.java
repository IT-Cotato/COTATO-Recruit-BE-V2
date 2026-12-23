package com.cotato.recruit.api.admin.member.dto;

import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.repository.MemberListRepository;
import com.cotato.recruit.domain.member.service.MemberListService;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

public record MemberListResponse(
        MemberListService.Summary summary,
        List<Item> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public record Item(String memberId, String displayName, String email, OffsetDateTime createdAt, MemberRole role) {
        static Item from(MemberListRepository.Row row) {
            return new Item(row.getId().toString(), row.getDisplayName(), row.getEmail(),
                    row.getCreatedAt().atOffset(ZoneOffset.UTC), row.getRole());
        }
    }

    public static MemberListResponse from(MemberListService.Result result) {
        var page = result.page();
        return new MemberListResponse(result.summary(), page.getContent().stream().map(Item::from).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }
}
