package dev.clearsight;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import dev.clearsight.support.TestSecrets;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class WalkingSkeletonTest {

    static {
        TestSecrets.applyIfAbsent();
        System.setProperty("SPRING_DATASOURCE_PASSWORD", TestSecrets.DB_PASSWORD);
    }

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16")
            .withDatabaseName("clearsight")
            .withUsername("clearsight")
            .withPassword(TestSecrets.DB_PASSWORD);

    @Autowired
    TestRestTemplate rest;

    @Autowired
    JdbcClient jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void healthIsUp() throws Exception {
        ResponseEntity<String> response = rest.getForEntity("/actuator/health", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = json.readTree(response.getBody());
        assertThat(body.get("status").asText()).isEqualTo("UP");
        assertThat(body.size()).isEqualTo(1);
    }

    @Test
    void flywayBaselineInsertedTheSchemaMarker() {
        Long versions = jdbc.sql("""
                select count(*) from flyway_schema_history
                where version = '1' and success = true
                """)
                .query(Long.class)
                .single();
        String marker = jdbc.sql("select value from app_meta where \"key\" = :key")
                .param("key", "schema")
                .query(String.class)
                .single();

        assertThat(versions).isEqualTo(1);
        assertThat(marker).isEqualTo("clearsight");
    }

    @Test
    void unknownPathIsProblemJsonNotFoundWithoutAStack() throws Exception {
        ResponseEntity<String> response = rest.getForEntity("/nope", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getHeaders().getContentType().toString()).contains(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        JsonNode body = json.readTree(response.getBody());
        assertThat(body.get("status").asInt()).isEqualTo(404);
        assertThat(body.get("code").asText()).isEqualTo("NOT_FOUND");
        assertNoStack(response.getBody());
    }

    @Test
    void deletingHealthIsProblemJsonMethodNotAllowedWithoutAStack() throws Exception {
        ResponseEntity<String> response = rest.exchange("/actuator/health", HttpMethod.DELETE, null, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getHeaders().getContentType().toString()).contains(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        JsonNode body = json.readTree(response.getBody());
        assertThat(body.get("status").asInt()).isEqualTo(405);
        assertThat(body.get("code").asText()).isEqualTo("METHOD_NOT_ALLOWED");
        assertNoStack(response.getBody());
    }

    @Test
    void onlyHealthAndInfoAreExposed() {
        assertThat(rest.getForEntity("/actuator/info", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rest.getForEntity("/actuator/env", String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private static void assertNoStack(String body) {
        assertThat(body).doesNotContain("\"trace\"");
        assertThat(body).doesNotContain("at dev.clearsight");
        assertThat(body).doesNotContain("java.lang.");
        assertThat(body.toLowerCase()).doesNotContain("stacktrace");
        assertThat(body.toLowerCase()).doesNotContain("stack trace");
    }
}
