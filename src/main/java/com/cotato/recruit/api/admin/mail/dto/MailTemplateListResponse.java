package com.cotato.recruit.api.admin.mail.dto;

import com.cotato.recruit.domain.mail.entity.MailTemplate;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.data.domain.Page;

public record MailTemplateListResponse(
        List<Item> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public record Item(
            @Schema(description = "문자열 템플릿 ID", example = "1") String templateId,
            String name,
            String senderName,
            String subject,
            long version,
            @Schema(description = "수정 시각(UTC)", example = "2027-01-01T09:00:00Z") OffsetDateTime updatedAt
    ) {
        static Item from(MailTemplate template) {
            return new Item(template.getId().toString(), template.getName(), template.getSenderName(),
                    template.getSubject(), template.getVersion(), template.getUpdatedAt().atOffset(ZoneOffset.UTC));
        }
    }

    public static MailTemplateListResponse from(Page<MailTemplate> page) {
        return new MailTemplateListResponse(page.getContent().stream().map(Item::from).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }
}
