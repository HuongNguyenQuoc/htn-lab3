package vn.htn.lab3;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Full start-up test. It needs the real .env (Supabase DB + MQTT broker),
 * so it only runs with: ./mvnw test -Dit=true
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "it", matches = "true")
class Lab3ApplicationTests {

	@Test
	void contextLoads() {
	}

}
