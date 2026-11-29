package dev.clearsight.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dev.clearsight.service.BankWebhookService;
import dev.clearsight.data.model.DemoFixtures;
import dev.clearsight.support.TestSecrets;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class SandboxPageTest {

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

    @org.springframework.test.context.DynamicPropertySource
    static void properties(org.springframework.test.context.DynamicPropertyRegistry registry) {
        registry.add("TRUST_PROXY", () -> "true");
        registry.add("CLEARSIGHT_POLL_DELAY_MS", () -> "200");
    }

    private static final AtomicInteger IP = new AtomicInteger(80);
    private static final List<String> SCENARIOS = List.of(
            "buyer-says-paid",
            "name-mismatch",
            "legit-payment",
            "close-match",
            "short-payment",
            "reused-payment");
    private static final List<String> SCREENS = List.of("S3", "S4", "S8", "S7", "S5", "S6");

    @Autowired
    TestRestTemplate rest;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    BankWebhookService webhooks;

    private final ObjectMapper json = new ObjectMapper();

    @AfterEach
    void cleanup() {
        jdbc.sql("delete from sandboxes").update();
    }

    @Test
    void ac55AndAc56EvidenceZipVerifies() throws Exception {
        JsonNode sandbox = create();
        byte[] zip = evidence(sandbox, DemoFixtures.ORDER_4790);
        Path dir = Files.createTempDirectory("clearsight-evidence");
        unzip(zip, dir);
        Process check = new ProcessBuilder("sha256sum", "-c", "manifest.sha256")
                .directory(dir.toFile())
                .redirectErrorStream(true)
                .start();
        String output = new String(check.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(check.waitFor()).isZero();
        assertThat(output).contains(
                "order.json: OK",
                "bank_credit.json: OK",
                "verdict.json: OK",
                "check_log.jsonl: OK",
                "statement.txt: OK",
                "evidence.pdf: OK");
        String manifest = Files.readString(dir.resolve("manifest.sha256"));
        assertThat(manifest).contains("evidence.pdf");
        byte[] pdf = Files.readAllBytes(dir.resolve("evidence.pdf"));
        String pdfText = new String(pdf, StandardCharsets.ISO_8859_1);
        assertThat(pdfText).startsWith("%PDF-1.4").contains("/Count 1").contains("DEMO").contains("Not legal advice");
        assertThat(pdfText.toLowerCase()).doesNotContain("freeze");
        byte[] credit = Files.readAllBytes(dir.resolve("bank_credit.json"));
        String signature = json.readTree(dir.resolve("order.json").toFile()).get("signatureHeader").asText();
        assertThat(webhooks.reverify(credit, signature)).isTrue();
        String statement = Files.readString(dir.resolve("statement.txt"));
        assertThat(statement).contains("DEMO").contains("Not legal advice").doesNotContainIgnoringCase("freeze");
        byte[] order = Files.readAllBytes(dir.resolve("order.json"));
        order[order.length / 2] ^= 1;
        Files.write(dir.resolve("order.json"), order);
        Process broken = new ProcessBuilder("sha256sum", "-c", "manifest.sha256")
                .directory(dir.toFile())
                .redirectErrorStream(true)
                .start();
        assertThat(broken.waitFor()).isNotZero();
    }

    @Test
    void ac57UnreleasedOrderHasNoEvidence() throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, "1900000000000004821");
        ResponseEntity<String> response = exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/orders/1900000000000004821/evidence.zip",
                auth(sandbox),
                HttpMethod.GET,
                null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(response.getBody()).get("code").asText()).isEqualTo("NOT_RELEASED");
    }

    @Test
    void ac58ScenariosRunInOrderToTheTraceScreens() throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, "1900000000000004821");
        for (int i = 0; i < SCENARIOS.size(); i++) {
            long started = System.nanoTime();
            ResponseEntity<String> response = scenario(sandbox, SCENARIOS.get(i));
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
            JsonNode body = json.readTree(response.getBody());
            assertThat(body.get("screen").asText()).isEqualTo(SCREENS.get(i));
            assertThat(orderScreen(sandbox, body.get("orderId").asText())).isEqualTo(SCREENS.get(i));
        }
        ResponseEntity<String> repeat = scenario(sandbox, "buyer-says-paid");
        assertThat(repeat.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(repeat.getBody()).get("code").asText()).isEqualTo("SCENARIO_ALREADY_RUN");
    }

    @Test
    void scenariosRefuseToRunOutOfOrder() throws Exception {
        JsonNode sandbox = create();
        ResponseEntity<String> response = scenario(sandbox, "legit-payment");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(response.getBody()).get("code").asText()).isEqualTo("SCENARIO_OUT_OF_ORDER");
    }

    @Test
    void ac59PageRendersNamesAsText() throws Exception {
        ResponseEntity<String> page = rest.getForEntity("/", String.class);
        assertThat(page.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(page.getBody()).contains("Demo: simulated Bybit and simulated bank. Clearsight never holds funds.");
        assertThat(page.getHeaders().getFirst("Content-Security-Policy")).contains("default-src 'self'");
        ResponseEntity<String> script = rest.getForEntity("/sandbox.js", String.class);
        assertThat(script.getBody()).contains("textContent").doesNotContain("innerHTML");
        JsonNode sandbox = create();
        ObjectNode body = json.createObjectNode();
        body.put("orderId", "1900000000000006109");
        body.put("buyerRealName", "<script>alert(1)</script>");
        body.put("quantity", "1");
        body.put("amount", "101000.00");
        ResponseEntity<String> created = exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/orders",
                auth(sandbox),
                HttpMethod.POST,
                body.toString());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        awaitOrder(sandbox, "1900000000000006109");
        ResponseEntity<String> state = exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/state",
                auth(sandbox),
                HttpMethod.GET,
                null);
        assertThat(state.getBody()).contains("<script>alert(1)</script>");
    }

    @Test
    void ac60ASecondScenarioWhileOneIsRunningIsBusy() throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, "1900000000000004821");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<ResponseEntity<String>> first = pool.submit(() -> scenario(sandbox, "buyer-says-paid"));
        Thread.sleep(300);
        ResponseEntity<String> second = scenario(sandbox, "name-mismatch");
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(second.getBody()).get("code").asText()).isEqualTo("SCENARIO_BUSY");
        assertThat(first.get().getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        pool.shutdownNow();
    }

    @Test
    void ac62ThirtyFirstActionIsLimitedAndAnotherSandboxIsNot() throws Exception {
        JsonNode sandbox = create();
        JsonNode other = create();
        for (int i = 0; i < 30; i++) {
            ResponseEntity<String> response = exchange(
                    "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/orders",
                    auth(sandbox),
                    HttpMethod.POST,
                    "{}");
            assertThat(response.getStatusCode()).isNotEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        }
        ResponseEntity<String> limited = exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/orders",
                auth(sandbox),
                HttpMethod.POST,
                "{}");
        assertThat(limited.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(json.readTree(limited.getBody()).get("code").asText()).isEqualTo("RATE_LIMITED");
        assertThat(limited.getHeaders().getFirst("Retry-After")).isNotBlank();
        ResponseEntity<String> spared = exchange(
                "/api/v1/sandboxes/" + other.get("sandboxId").asText() + "/orders",
                auth(other),
                HttpMethod.POST,
                "{}");
        assertThat(spared.getStatusCode()).isNotEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void ac65PreflightReturnsCorsHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.add("Origin", "https://clearsight.example");
        headers.add("Access-Control-Request-Method", "GET");
        ResponseEntity<String> response = rest.exchange("/api/v1/screen", HttpMethod.OPTIONS, new HttpEntity<>(headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(response.getHeaders().getFirst("Access-Control-Allow-Origin")).isEqualTo("*");
        assertThat(response.getHeaders().getFirst("Access-Control-Allow-Methods")).contains("GET");
    }

    private byte[] evidence(JsonNode sandbox, String orderId) {
        ResponseEntity<byte[]> response = rest.exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/orders/" + orderId + "/evidence.zip",
                HttpMethod.GET,
                new HttpEntity<>(auth(sandbox)),
                byte[].class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private void unzip(byte[] zip, Path dir) throws Exception {
        try (ZipInputStream input = new ZipInputStream(new ByteArrayInputStream(zip))) {
            java.util.zip.ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                Files.write(dir.resolve(entry.getName()), input.readAllBytes());
            }
        }
    }

    private ResponseEntity<String> scenario(JsonNode sandbox, String name) {
        return exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/scenarios/" + name,
                auth(sandbox),
                HttpMethod.POST,
                "");
    }

    private String orderScreen(JsonNode sandbox, String orderId) throws Exception {
        ResponseEntity<String> response = exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/state",
                auth(sandbox),
                HttpMethod.GET,
                null);
        for (JsonNode order : json.readTree(response.getBody()).get("orders")) {
            if (orderId.equals(order.get("orderId").asText())) {
                return order.get("screen").asText();
            }
        }
        throw new AssertionError("missing " + orderId);
    }

    private void awaitOrder(JsonNode sandbox, String orderId) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(4).toNanos();
        while (System.nanoTime() < deadline) {
            ResponseEntity<String> response = exchange(
                    "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/state",
                    auth(sandbox),
                    HttpMethod.GET,
                    null);
            for (JsonNode order : json.readTree(response.getBody()).get("orders")) {
                if (orderId.equals(order.get("orderId").asText())) {
                    return;
                }
            }
            Thread.sleep(40);
        }
        throw new AssertionError("timed out waiting for " + orderId);
    }

    private JsonNode create() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Forwarded-For", "192.0.2." + IP.getAndIncrement());
        ResponseEntity<String> response = rest.exchange("/api/v1/sandboxes", HttpMethod.POST, new HttpEntity<>(headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(response.getBody());
    }

    private ResponseEntity<String> exchange(String path, HttpHeaders headers, HttpMethod method, String body) {
        return rest.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private HttpHeaders auth(JsonNode sandbox) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(sandbox.get("sandboxToken").asText());
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        return headers;
    }
}
