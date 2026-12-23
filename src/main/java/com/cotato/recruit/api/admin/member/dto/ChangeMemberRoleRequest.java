package com.cotato.recruit.api.admin.member.dto;

import com.cotato.recruit.domain.member.entity.MemberRole;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public record ChangeMemberRoleRequest(
        @Schema(description = "변경할 권한", allowableValues = {"MEMBER", "ADMIN"}, example = "ADMIN")
        @NotNull @Pattern(regexp = "MEMBER|ADMIN", message = "권한은 MEMBER 또는 ADMIN이어야 합니다.") String role,
        @Schema(description = "목록에서 확인한 대상 회원의 roleVersion", example = "0", minimum = "0")
        @JsonDeserialize(using = RoleVersionDeserializer.class)
        @NotNull @PositiveOrZero Long expectedRoleVersion
) {
    public MemberRole nextRole() {
        return MemberRole.valueOf(role);
    }

    // 소수나 문자열을 Long으로 자동 변환하면 사용자가 확인하지 않은 버전과 일치할 수 있다.
    static final class RoleVersionDeserializer extends ValueDeserializer<Long> {
        @Override
        public Long deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Long.class, "권한 버전은 정수여야 합니다.");
            }
            return parser.getLongValue();
        }
    }
}
