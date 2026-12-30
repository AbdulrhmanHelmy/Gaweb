package eg.gaweb;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.client.RestClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FoundationTest {
    @LocalServerPort int port;

    @Test
    void probesAndAccess() {
        var client = RestClient.create("http://localhost:" + port);
        for (String path : new String[]{"liveness", "readiness"}) {
            assertTrue(client.get().uri("/actuator/health/" + path).retrieve().body(String.class).contains("\"UP\""));
        }
        assertEquals(403, (int) client.get().uri("/private").exchange((req, res) -> res.getStatusCode().value()));
    }
}

@Testcontainers
@EnabledIfEnvironmentVariable(named="CONTAINER_TEST", matches="true")
class DatabaseTest extends FoundationTest {
    @Container
    static PostgreSQLContainer<?> database = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", database::getJdbcUrl);
        registry.add("spring.datasource.username", database::getUsername);
        registry.add("spring.datasource.password", database::getPassword);
    }
}
