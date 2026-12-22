package com.cotato.recruit.domain.auth.token;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cotato.recruit.domain.auth.jwt.JwtTestKeys;
import com.cotato.recruit.domain.member.service.GoogleProfile;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import com.cotato.recruit.support.MySqlTestConfiguration;
import com.cotato.recruit.support.RedisTestConfiguration;
import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
@ActiveProfiles({"test", "jwt", "redis"})
@Import({MySqlTestConfiguration.class, RedisTestConfiguration.class})
abstract class TokenIntegrationSupport {

    @TempDir static Path directory;

    @DynamicPropertySource
    static void keys(DynamicPropertyRegistry registry) throws IOException {
        JwtTestKeys.writeKeys(directory).forEach((name, path) -> registry.add(name, path::toString));
    }

    @Autowired TokenService tokens;
    @Autowired MemberLoginService members;

    long newMember() {
        return members.login(new GoogleProfile(UUID.randomUUID().toString(), "test@example.org", "테스트")).getId();
    }

    static void rejects(ErrorCode expected, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(RecruitException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(expected));
    }
}
