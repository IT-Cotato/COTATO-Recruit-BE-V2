package com.cotato.recruit;

import com.cotato.recruit.support.MySqlTestConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@Import(MySqlTestConfiguration.class)
class RecruitApplicationTests {

	@Test
	void contextLoads() {
	}

}
