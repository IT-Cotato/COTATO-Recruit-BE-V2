package com.cotato.recruit.api.admin.mail.dto;

import com.cotato.recruit.domain.mail.entity.MailTemplateContent;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record SaveMailTemplateRequest(
        @NotBlank(message = "템플릿 이름을 입력해 주세요.")
        @Size(max = MailTemplateContent.NAME_LIMIT, message = "템플릿 이름은 100자 이하여야 합니다.")
        @Schema(example = "서류 합격 발표 안내") String name,
        @NotBlank(message = "발신자 이름을 입력해 주세요.")
        @Size(max = MailTemplateContent.SENDER_LIMIT, message = "발신자 이름은 50자 이하여야 합니다.")
        @Schema(example = "코테이토 COTATO") String senderName,
        @NotBlank(message = "메일 제목을 입력해 주세요.")
        @Size(max = MailTemplateContent.SUBJECT_LIMIT, message = "메일 제목은 80자 이하여야 합니다.")
        @Schema(example = "코테이토 서류 심사 결과를 확인해 주세요") String subject,
        @NotBlank(message = "메일 본문을 입력해 주세요.")
        @Size(max = MailTemplateContent.BODY_LIMIT, message = "메일 본문은 100,000자 이하여야 합니다.")
        @Schema(description = "본문 HTML. 허용 서식과 HTTPS 링크·이미지를 보관한다.",
                example = "<p>마이페이지에서 결과를 확인해 주세요.</p>") String body,
        @PositiveOrZero(message = "version은 0 이상이어야 합니다.")
        @Schema(description = "수정 시 필수. 조회한 템플릿의 버전", example = "0") Long version
) {
    public MailTemplateContent toContent() {
        return new MailTemplateContent(name, senderName, subject, body);
    }
}
