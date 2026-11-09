package com.ngtoan.cinema;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
abstract class SqlServerIntegrationSupport {
    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry registry) {
        AuthTestKeys.configure(registry);
        // Cached test contexts have separate simple brokers; publish explicitly in notification tests.
        registry.add("cinema.notifications.worker-delay-ms", () -> "86400000");
        String url = System.getenv("CINEMA_TEST_JDBC_URL");
        if (url == null || !url.matches("(?i)^jdbc:sqlserver://[^;\\r\\n]+;databaseName=QuanLiCinemaMappingTest;[^\\r\\n]*$")
                || url.toLowerCase(java.util.Locale.ROOT).indexOf("databasename=") != url.toLowerCase(java.util.Locale.ROOT).lastIndexOf("databasename=")) {
            throw new IllegalStateException("Provide CINEMA_TEST_JDBC_URL for the isolated mapping database via the local or CI test script.");
        }
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.flyway.url", () -> url);
        registry.add("logging.level.org.hibernate.engine.jdbc.spi.SqlExceptionHelper", () -> "OFF");
    }
}
