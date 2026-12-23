package com.cotato.recruit.global.common.response;

import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.global.exception.ErrorCode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.json.JsonMapper;

class ResponseTimestampTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void successAndCreatedRenderKoreanTimeInTheUtcWorker() {
        Instant start = Instant.now();
        assertKoreanTime(ApiResponse.success(null), start);
        assertKoreanTime(ApiResponse.created("ok"), start);
    }

    @Test
    void bothErrorFactoriesUseTheSameKoreanTimestamp() {
        var request = new MockHttpServletRequest("GET", "/test");
        Instant start = Instant.now();
        assertKoreanTime(ErrorResponse.of(ErrorCode.COMMON_NOT_FOUND, request), start);
        assertKoreanTime(ErrorResponse.of(ErrorCode.COMMON_BAD_REQUEST, "test", request), start);
    }

    private void assertKoreanTime(Object response, Instant start) {
        var node = json.readTree(json.writeValueAsBytes(response));
        var timestamp = node.path("timestamp").asString();
        assertThat(timestamp).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        var local = LocalDateTime.parse(timestamp, DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss"));
        assertThat(local.toInstant(ZoneOffset.ofHours(9)))
                .isBetween(start.truncatedTo(ChronoUnit.SECONDS), Instant.now());
    }
}
