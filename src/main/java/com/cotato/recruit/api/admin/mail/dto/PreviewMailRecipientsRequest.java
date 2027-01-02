package com.cotato.recruit.api.admin.mail.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record PreviewMailRecipientsRequest(
        @NotNull(message = "직접 입력 목록이 필요합니다. 비어 있으면 빈 배열을 보내세요.")
        @Size(max = 1000, message = "직접 입력은 최대 1,000개까지 미리 볼 수 있습니다.")
        @Schema(description = "주소 하나씩 배열에 담는다. 비어 있거나 형식이 잘못된 값은 응답에서 인덱스로 알린다.")
        List<@Size(max = 320, message = "이메일 입력은 320자 이하여야 합니다.") String> directEmails,
        @Size(max = 1000, message = "제외 목록은 최대 1,000개까지 받을 수 있습니다.")
        @Schema(description = "발송 대상에서 뺄 주소. 생략하면 빈 배열로 처리한다.")
        List<@Size(max = 320, message = "제외 주소는 320자 이하여야 합니다.") String> excludedEmails
) {
    public PreviewMailRecipientsRequest {
        if (excludedEmails == null) {
            excludedEmails = List.of();
        }
    }
}
