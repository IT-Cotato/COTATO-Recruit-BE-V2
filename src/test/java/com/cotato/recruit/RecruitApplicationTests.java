package com.cotato.recruit;

import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.member.service.MasterBootstrapService;
import com.cotato.recruit.support.MySqlTestConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@Import(MySqlTestConfiguration.class)
class RecruitApplicationTests {

	@Test
	void serverDoesNotLoadMasterBootstrap(@Autowired ApplicationContext context) {
		assertThat(context.getBeansOfType(MasterBootstrapService.class)).isEmpty();
	}

	@Test
	void applicationIsHealthyWithoutRedis(@Autowired ApplicationContext context, @Autowired HealthEndpoint health) {
		assertThat(context.getBeansOfType(RedisConnectionFactory.class)).isEmpty();
		assertThat(health.health().getStatus()).isEqualTo(Status.UP);
	}

}
