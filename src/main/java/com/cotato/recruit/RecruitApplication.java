package com.cotato.recruit;

import com.cotato.recruit.global.config.TimeConfig;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")
@SpringBootApplication
public class RecruitApplication {

	public static void main(String[] args) {
		TimeConfig.requireUtcJvm();
		if (args.length > 0 && MasterBootstrapCommand.NAME.equals(args[0])) {
			System.exit(MasterBootstrapCommand.run(args));
			return;
		}
		SpringApplication.run(RecruitApplication.class, args);
	}

}
