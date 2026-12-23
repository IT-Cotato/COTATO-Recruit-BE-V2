package com.cotato.recruit.api.admin.member.dto;

import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.entity.MemberRoleHistory.ActorType;
import com.cotato.recruit.domain.member.entity.MemberRoleHistory.ChangeType;
import com.cotato.recruit.domain.member.repository.MemberRoleHistoryRepository.Row;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.Page;

public record MemberRoleHistoryResponse(
        List<Item> content,
        int page,
        int size,
        @Schema(description = "조회 조건에 일치하는 이력 수") long totalElements,
        int totalPages
) {
    @Schema(name = "AdminMemberRoleHistoryItem")
    public record Item(
            @Schema(description = "이력 ID", example = "101") String historyId,
            @Schema(description = "권한이 변경된 회원 ID", example = "42") String targetMemberId,
            @Schema(description = "대상 회원의 현재 표시 이름", types = {"string", "null"}) String targetDisplayName,
            @Schema(description = "최초 마스터 지정은 SYSTEM, 운영진 부여·회수는 MEMBER") ActorType actorType,
            @Schema(description = "권한을 변경한 회원 ID. SYSTEM이면 null", types = {"string", "null"}) String actorMemberId,
            @Schema(description = "변경자의 현재 표시 이름. SYSTEM이면 null", types = {"string", "null"}) String actorDisplayName,
            MemberRole previousRole,
            MemberRole newRole,
            ChangeType changeType,
            @Schema(description = "해당 변경 직후의 대상 회원 권한 버전") long roleVersion,
            @Schema(description = "변경 일시(UTC)", example = "2026-01-02T03:04:05.123456Z") OffsetDateTime createdAt
    ) {
        static Item from(Row row) {
            return new Item(row.getId().toString(), row.getTargetMemberId().toString(), row.getTargetDisplayName(),
                    row.getActorType(), Objects.toString(row.getActorMemberId(), null), row.getActorDisplayName(),
                    row.getPreviousRole(), row.getNewRole(), row.getChangeType(), row.getRoleVersion(),
                    row.getCreatedAt().atOffset(ZoneOffset.UTC));
        }
    }

    public static MemberRoleHistoryResponse from(Page<Row> page) {
        return new MemberRoleHistoryResponse(page.getContent().stream().map(Item::from).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }
}
