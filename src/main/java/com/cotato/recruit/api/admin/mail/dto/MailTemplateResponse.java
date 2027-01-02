package com.cotato.recruit.api.admin.mail.dto;

import com.cotato.recruit.domain.mail.entity.MailTemplate;
import com.cotato.recruit.domain.mail.entity.MailTemplateContent;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

public record MailTemplateResponse(
        @Schema(description = "문자열 템플릿 ID", example = "1") String templateId,
        String name,
        String senderName,
        String subject,
        @Schema(description = "허용한 서식으로 정리한 본문 HTML") String body,
        @Schema(description = "수정 요청에 전달할 버전") long version,
        @Schema(description = "수정한 운영진의 문자열 회원 ID. 기본 템플릿은 null",
                types = {"string", "null"}) String updatedBy,
        @Schema(description = "생성 시각(UTC)", example = "2027-01-01T09:00:00Z") OffsetDateTime createdAt,
        @Schema(description = "수정 시각(UTC)", example = "2027-01-01T09:00:00Z") OffsetDateTime updatedAt
) {
    public static MailTemplateResponse from(MailTemplate template) {
        return new MailTemplateResponse(template.getId().toString(), template.getName(), template.getSenderName(),
                template.getSubject(), MailTemplateContent.cleanHtml(template.getBody()), template.getVersion(),
                Objects.toString(template.getUpdatedBy(), null), template.getCreatedAt().atOffset(ZoneOffset.UTC),
                template.getUpdatedAt().atOffset(ZoneOffset.UTC));
    }
}
