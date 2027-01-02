package com.cotato.recruit.api.admin.mail.dto;

import com.cotato.recruit.domain.mail.service.MailRecipientPreviewService;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record MailRecipientPreviewResponse(
        @Schema(description = "처음 입력한 순서로 정리한 실제 대상 주소") List<String> recipients,
        @Schema(description = "중복·제외·형식 오류 제거 후 수신자 수") int totalCount,
        @Schema(description = "대소문자를 무시하고 중복 제거한 입력 개수") int duplicateCount,
        @Schema(description = "중복 제거 후 제외 목록에 해당하는 고유 수신자 수") int excludedCount,
        int invalidCount,
        @Schema(description = "형식이 잘못된 직접 입력의 0부터 시작하는 인덱스") List<Integer> invalidIndices
) {
    public static MailRecipientPreviewResponse from(MailRecipientPreviewService.Result result) {
        return new MailRecipientPreviewResponse(result.recipients(), result.recipients().size(), result.duplicateCount(),
                result.excludedCount(), result.invalidIndices().size(), result.invalidIndices());
    }
}
