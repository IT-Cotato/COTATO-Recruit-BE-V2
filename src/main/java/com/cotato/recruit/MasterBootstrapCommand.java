package com.cotato.recruit;

import com.cotato.recruit.domain.member.service.MasterBootstrapService;
import com.cotato.recruit.global.config.TimeConfig;
import java.io.Console;
import java.util.Arrays;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/** 일반 서버의 컴포넌트 스캔 대상에서 제외하고 명령을 실행할 때만 직접 로드한다. */
@EnableAutoConfiguration
@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")
@Import({TimeConfig.class, MasterBootstrapService.class})
public class MasterBootstrapCommand {

    static final String NAME = "bootstrap-master";

    static int run(String[] args) {
        Console console = System.console();
        if (args.length != 1 || console == null) {
            System.err.println("대화형 터미널에서 bootstrap-master만 지정하세요. 식별 정보는 인자로 받지 않습니다.");
            return 2;
        }

        try {
            long memberId = Long.parseLong(read(console, "회원 ID"));
            String googleSub = read(console, "Google sub");
            try (var context = new SpringApplicationBuilder(MasterBootstrapCommand.class)
                    .bannerMode(Banner.Mode.OFF)
                    .web(WebApplicationType.NONE)
                    .run("--spring.main.web-application-type=none",
                            "--spring.flyway.enabled=false", "--spring.sql.init.mode=never",
                            "--spring.jpa.hibernate.ddl-auto=validate", "--spring.jpa.show-sql=false",
                            "--logging.level.root=OFF")) {
                var result = context.getBean(MasterBootstrapService.class).initialize(memberId, googleSub);
                console.printf("%s%n", result);
            }
            return 0;
        } catch (IllegalArgumentException e) {
            System.err.println("입력한 회원 ID와 Google sub 형식을 확인하세요.");
            return 2;
        } catch (RuntimeException e) {
            // 식별자, 데이터베이스 연결 정보, SQL 예외 원문을 터미널에 남기지 않는다.
            System.err.println("마스터 지정 실패. 대상 계정, 기존 마스터와 이력, DB 연결 및 스키마를 확인하세요.");
            return 1;
        }
    }

    private static String read(Console console, String label) {
        char[] value = console.readPassword("%s (숨김) > ", label);
        if (value == null) {
            throw new IllegalArgumentException();
        }
        try {
            return new String(value);
        } finally {
            Arrays.fill(value, '\0');
        }
    }
}
