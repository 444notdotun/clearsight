package dev.clearsight.sandbox;

import dev.clearsight.data.model.DemoFixtures;
import dev.clearsight.service.impl.ExpiredSandboxCleaner;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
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

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import dev.clearsight.client.BybitSigner;
import dev.clearsight.crypto.Hmacs;
import dev.clearsight.support.TestSecrets;
import org.slf4j.LoggerFactory;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class SandboxBybitTest {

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

    private static final AtomicInteger IP = new AtomicInteger(1);

    @Autowired
    TestRestTemplate rest;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    BybitSigner signer;

    @Autowired
    ExpiredSandboxCleaner cleaner;

    @LocalServerPort
    int port;

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newHttpClient();

    @AfterEach
    void deleteSandboxes() {
        jdbc.sql("delete from sandboxes").update();
    }

    @Test
    void ac4CreatesSandboxWithOneTimeToken() throws Exception {
        JsonNode created = create(nextIp());
        String token = created.get("sandboxToken").asText();
        byte[] raw = Base64.getUrlDecoder().decode(token.substring(4));

        assertThat(created.get("sandboxId").asText()).startsWith("sbx_");
        assertThat(token).startsWith("sbt_");
        assertThat(raw).hasSizeGreaterThanOrEqualTo(32);
        assertThat(created.get("seller").get("displayName").asText()).isEqualTo("Demo Seller");
        Instant expiresAt = Instant.parse(created.get("expiresAt").asText());
        assertThat(Duration.between(Instant.now(), expiresAt)).isBetween(Duration.ofMinutes(59), Duration.ofMinutes(61));

        String stored = jdbc.sql("select token_hash from sandboxes where id = :id")
                .param("id", created.get("sandboxId").asText())
                .query(String.class)
                .single();
        assertThat(stored).isNotEqualTo(token);
        assertThat(stored).doesNotContain(token);
        assertThat(stored).hasSize(64);
    }

    @Test
    void ac5OtherSandboxTokenChangesNothing() throws Exception {
        JsonNode a = create(nextIp());
        JsonNode b = create(nextIp());
        String orderId = "1900000000000004701";
        postOrder(a, orderId, "DEMO BUYER", "1", "1000.00");
        int before = orderCount(a.get("sandboxId").asText());

        ResponseEntity<String> response = exchange(
                "/api/v1/sandboxes/" + a.get("sandboxId").asText() + "/orders/" + orderId + "/mark-paid",
                HttpMethod.POST,
                auth(b, nextIp()),
                null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(code(response)).isEqualTo("SANDBOX_NOT_FOUND");
        assertThat(orderCount(a.get("sandboxId").asText())).isEqualTo(before);
        assertThat(mockStatus(a.get("sandboxId").asText(), orderId)).isEqualTo(10);
    }

    @Test
    void missingAndMalformedTokensAreUnauthenticated() throws Exception {
        JsonNode created = create(nextIp());
        String path = "/api/v1/sandboxes/" + created.get("sandboxId").asText() + "/state";

        ResponseEntity<String> missing = rest.getForEntity(path, String.class);
        ResponseEntity<String> malformed = exchange(path, HttpMethod.GET, bearer("not-a-token", nextIp()), null);

        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(code(missing)).isEqualTo("UNAUTHENTICATED");
        assertThat(malformed.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(code(malformed)).isEqualTo("UNAUTHENTICATED");
    }

    @Test
    void ac6ExpiredSandboxIsGoneAndCleanerDeletesIt() throws Exception {
        JsonNode created = create(nextIp());
        String id = created.get("sandboxId").asText();
        jdbc.sql("update sandboxes set expires_at = now() - interval '1 minute' where id = :id")
                .param("id", id)
                .update();

        ResponseEntity<String> response = exchange("/api/v1/sandboxes/" + id + "/state", HttpMethod.GET, auth(created, nextIp()), null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.GONE);
        assertThat(code(response)).isEqualTo("SANDBOX_EXPIRED");
        assertThat(countSandbox(id)).isEqualTo(1);

        Logger logger = (Logger) LoggerFactory.getLogger(ExpiredSandboxCleaner.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThat(cleaner.deleteExpired()).isEqualTo(1);
        } finally {
            logger.detachAppender(appender);
        }
        assertThat(countSandbox(id)).isZero();
        assertThat(appender.list).anyMatch(event -> event.getFormattedMessage().contains("expired sandboxes deleted count=1"));
        assertThat(appender.list).noneMatch(event -> event.getFormattedMessage().contains(created.get("sandboxToken").asText()));
    }

    @Test
    void ac7TwentySixthSandboxIsCapacity() throws Exception {
        jdbc.sql("delete from sandboxes").update();
        for (int i = 1; i <= 25; i++) {
            ResponseEntity<String> response = rest.exchange(
                    "/api/v1/sandboxes",
                    HttpMethod.POST,
                    new HttpEntity<>(xff("203.0.113." + i)),
                    String.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        }
        ResponseEntity<String> rejected = rest.exchange(
                "/api/v1/sandboxes",
                HttpMethod.POST,
                new HttpEntity<>(xff("203.0.113.26")),
                String.class);
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(code(rejected)).isEqualTo("SANDBOX_CAPACITY");
        assertThat(rejected.getHeaders().getFirst("Retry-After")).isNotBlank();
    }

    @Test
    void eleventhSandboxFromOneIpIsRateLimited() throws Exception {
        HttpHeaders headers = xff("192.0.2.250");
        for (int i = 0; i < 10; i++) {
            ResponseEntity<String> response = rest.exchange("/api/v1/sandboxes", HttpMethod.POST, new HttpEntity<>(headers), String.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        }
        ResponseEntity<String> rejected = rest.exchange("/api/v1/sandboxes", HttpMethod.POST, new HttpEntity<>(headers), String.class);
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(code(rejected)).isEqualTo("RATE_LIMITED");
        assertThat(rejected.getHeaders().getFirst("Retry-After")).isNotBlank();
    }

    @Test
    void clientIpIsTheRightMostForwardedEntry() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Forwarded-For", "10.1.2.3, 203.0.113.50");
        ResponseEntity<String> response = rest.exchange("/api/v1/sandboxes", HttpMethod.POST, new HttpEntity<>(headers), String.class);
        JsonNode created = json.readTree(response.getBody());
        String stored = jdbc.sql("select creator_ip_hash from sandboxes where id = :id")
                .param("id", created.get("sandboxId").asText())
                .query(String.class)
                .single();
        String salt = System.getenv("IP_SALT") != null ? System.getenv("IP_SALT") : System.getProperty("IP_SALT");
        assertThat(stored).isEqualTo(Hmacs.sha256Hex(salt, "203.0.113.50"));
        assertThat(stored).isNotEqualTo(Hmacs.sha256Hex(salt, "10.1.2.3"));
        assertThat(stored).doesNotContain("203.0.113.50");
    }

    @Test
    void ac8BadSignatureChangesNothing() throws Exception {
        JsonNode created = create(nextIp());
        String id = created.get("sandboxId").asText();
        String body = "{\"orderId\":\"1900000000000004824\"}";
        int before = mockStatus(id, "1900000000000004824");

        JsonNode badSign = bybit(id, "/v5/p2p/order/finish", body, "00", null);
        JsonNode oldTimestamp = bybit(id, "/v5/p2p/order/finish", body, null, "1");
        JsonNode missing = bybit(id, "/v5/p2p/order/finish", body, "", null);

        assertThat(badSign.get("ret_code").asInt()).isEqualTo(10004);
        assertThat(oldTimestamp.get("ret_code").asInt()).isEqualTo(10004);
        assertThat(missing.get("ret_code").asInt()).isEqualTo(10004);
        assertThat(mockStatus(id, "1900000000000004824")).isEqualTo(before);
    }

    @Test
    void ac9FinishRequiresStatusTwentyAndIsNotRepeated() throws Exception {
        JsonNode created = create(nextIp());
        String id = created.get("sandboxId").asText();
        String body = "{\"orderId\":\"1900000000000004824\"}";

        JsonNode first = bybit(id, "/v5/p2p/order/finish", body, null, null);
        JsonNode second = bybit(id, "/v5/p2p/order/finish", body, null, null);

        assertThat(first.get("ret_code").asInt()).isZero();
        assertThat(mockStatus(id, "1900000000000004824")).isEqualTo(50);
        assertThat(second.get("ret_code").asInt()).isNotZero();
        assertThat(mockStatus(id, "1900000000000004824")).isEqualTo(50);
    }

    @Test
    void ac10FinishOnUnpaidOrderIsRejected() throws Exception {
        JsonNode created = create(nextIp());
        String id = created.get("sandboxId").asText();
        JsonNode response = bybit(id, "/v5/p2p/order/finish", "{\"orderId\":\"1900000000000004821\"}", null, null);

        assertThat(response.get("ret_code").asInt()).isNotZero();
        assertThat(mockStatus(id, "1900000000000004821")).isEqualTo(10);
    }

    @Test
    void ac11DuplicateMessageUuidStoresOneRow() throws Exception {
        JsonNode created = create(nextIp());
        String id = created.get("sandboxId").asText();
        String body = "{\"orderId\":\"1900000000000004821\",\"contentType\":\"str\",\"message\":\"DEMO notice\",\"msgUuid\":\"demo-msg-001\"}";

        JsonNode first = bybit(id, "/v5/p2p/order/message/send", body, null, null);
        JsonNode second = bybit(id, "/v5/p2p/order/message/send", body, null, null);

        assertThat(first.get("ret_code").asInt()).isZero();
        assertThat(second.get("ret_code").asInt()).isZero();
        Long count = jdbc.sql("""
                select count(*) from mock_bybit_messages
                where sandbox_id = :id and msg_uuid = 'demo-msg-001'
                """)
                .param("id", id)
                .query(Long.class)
                .single();
        assertThat(count).isEqualTo(1);
    }

    @Test
    void ac12AndFixturesAreProjectedWithUniqueOpenAmounts() throws Exception {
        JsonNode created = create(nextIp());
        String id = created.get("sandboxId").asText();
        String token = created.get("sandboxToken").asText();

        JsonNode released = jdbcOrder(id, "1900000000000004790");
        assertThat(released.get("state").asText()).isEqualTo("RELEASED");
        assertThat(released.get("bybitStatus").asInt()).isEqualTo(50);
        assertThat(released.get("amountKobo").asLong()).isEqualTo(12_400_000L);
        assertThat(Instant.parse(released.get("createdAt").asText())).isEqualTo(DemoFixtures.ORDER_4790_CREATED);

        JsonNode awaiting = awaitOrder(id, token, "1900000000000004821");
        JsonNode priced = awaitOrder(id, token, "1900000000000004822");
        JsonNode marked = awaitOrder(id, token, "1900000000000004824");

        assertThat(awaiting.get("state").asText()).isEqualTo("AWAITING_PAYMENT");
        assertThat(awaiting.get("bybitStatus").asInt()).isEqualTo(10);
        assertThat(jdbcOrder(id, "1900000000000004821").get("amountKobo").asLong()).isEqualTo(18_600_000L);
        assertThat(priced.get("amountNgn").asText()).isEqualTo("155,000.00");
        assertThat(jdbcOrder(id, "1900000000000004822").get("amountKobo").asLong()).isEqualTo(15_500_000L);
        assertThat(marked.get("state").asText()).isEqualTo("BUYER_MARKED_PAID");
        assertThat(jdbcOrder(id, "1900000000000004824").get("amountKobo").asLong()).isEqualTo(23_250_000L);

        Long distinctOpen = jdbc.sql("""
                select count(distinct amount) from mock_bybit_orders
                where sandbox_id = :id and status in (10, 20)
                """)
                .param("id", id)
                .query(Long.class)
                .single();
        Long openRows = jdbc.sql("""
                select count(*) from mock_bybit_orders
                where sandbox_id = :id and status in (10, 20)
                """)
                .param("id", id)
                .query(Long.class)
                .single();
        assertThat(distinctOpen).isEqualTo(openRows);
    }

    @Test
    void ac13UnparseableAmountIsReviewAndNotRounded() throws Exception {
        JsonNode created = create(nextIp());
        postOrder(created, "1900000000000009999", "DEMO BUYER", "1", "186000.005");
        JsonNode projected = awaitOrder(created.get("sandboxId").asText(), created.get("sandboxToken").asText(), "1900000000000009999");

        assertThat(projected.get("state").asText()).isEqualTo("REVIEW");
        assertThat(projected.get("reason").asText()).isEqualTo("AMOUNT_UNPARSEABLE");
        assertThat(projected.get("amountNgn").isNull()).isTrue();
        Long rounded = jdbc.sql("""
                select count(*) from orders
                where sandbox_id = :id and id = '1900000000000009999' and amount_kobo in (18600000, 18600001)
                """)
                .param("id", created.get("sandboxId").asText())
                .query(Long.class)
                .single();
        assertThat(rounded).isZero();
    }

    @Test
    void ac14MarkPaidWithoutCreditBecomesBuyerMarkedPaid() throws Exception {
        JsonNode created = create(nextIp());
        String id = created.get("sandboxId").asText();
        awaitOrder(id, created.get("sandboxToken").asText(), "1900000000000004821");

        ResponseEntity<String> response = exchange(
                "/api/v1/sandboxes/" + id + "/orders/1900000000000004821/mark-paid",
                HttpMethod.POST,
                auth(created, nextIp()),
                null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode projected = awaitState(id, created.get("sandboxToken").asText(), "1900000000000004821", "BUYER_MARKED_PAID");
        assertThat(projected.get("bybitStatus").asInt()).isEqualTo(20);
        Long bound = jdbc.sql("""
                select count(*) from bank_credits
                where sandbox_id = :id and bound_order_id = '1900000000000004821'
                """)
                .param("id", id)
                .query(Long.class)
                .single();
        assertThat(bound).isZero();
    }

    private JsonNode create(String ip) throws Exception {
        ResponseEntity<String> response = rest.exchange(
                "/api/v1/sandboxes", HttpMethod.POST, new HttpEntity<>(xff(ip)), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(response.getBody());
    }

    private void postOrder(JsonNode sandbox, String orderId, String buyer, String quantity, String amount) throws Exception {
        String body = json.writeValueAsString(java.util.Map.of(
                "orderId", orderId,
                "buyerRealName", buyer,
                "quantity", quantity,
                "amount", amount));
        ResponseEntity<String> response = exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/orders",
                HttpMethod.POST,
                auth(sandbox, nextIp()),
                body);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private JsonNode awaitOrder(String sandboxId, String token, String orderId) throws Exception {
        return awaitState(sandboxId, token, orderId, null);
    }

    private JsonNode awaitState(String sandboxId, String token, String orderId, String state) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
        while (System.nanoTime() < deadline) {
            for (JsonNode order : state(sandboxId, token).get("orders")) {
                if (!orderId.equals(order.get("orderId").asText())) {
                    continue;
                }
                if (state == null || state.equals(order.get("state").asText())) {
                    return order;
                }
            }
            Thread.sleep(50);
        }
        throw new AssertionError("timed out waiting for " + orderId + (state == null ? "" : " " + state));
    }

    private JsonNode state(String sandboxId, String token) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        ResponseEntity<String> response = rest.exchange(
                "/api/v1/sandboxes/" + sandboxId + "/state", HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return json.readTree(response.getBody());
    }

    private JsonNode bybit(String sandboxId, String path, String body, String signatureOverride, String timestamp) throws Exception {
        String apiKey = "mk_" + sandboxId;
        String stamp = timestamp == null ? Long.toString(System.currentTimeMillis()) : timestamp;
        String signature = signatureOverride == null
                ? signer.sign(signer.deriveSecret(apiKey), stamp, apiKey, "5000", body)
                : signatureOverride;
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/bybit-mock" + path))
                .header("Content-Type", "application/json")
                .header("X-BAPI-API-KEY", apiKey)
                .header("X-BAPI-TIMESTAMP", stamp)
                .header("X-BAPI-RECV-WINDOW", "5000")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (!signature.isEmpty()) {
            builder.header("X-BAPI-SIGN", signature);
        }
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private ResponseEntity<String> exchange(String path, HttpMethod method, HttpHeaders headers, String body) {
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private HttpHeaders auth(JsonNode sandbox, String ip) {
        HttpHeaders headers = xff(ip);
        headers.setBearerAuth(sandbox.get("sandboxToken").asText());
        return headers;
    }

    private static HttpHeaders bearer(String token, String ip) {
        HttpHeaders headers = xff(ip);
        headers.setBearerAuth(token);
        return headers;
    }

    private static HttpHeaders xff(String ip) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Forwarded-For", ip);
        return headers;
    }

    private static String nextIp() {
        return "192.0.2." + IP.getAndIncrement();
    }

    private String code(ResponseEntity<String> response) throws Exception {
        return json.readTree(response.getBody()).get("code").asText();
    }

    private int orderCount(String sandboxId) {
        return jdbc.sql("select count(*) from orders where sandbox_id = :id")
                .param("id", sandboxId)
                .query(Long.class)
                .single()
                .intValue();
    }

    private int mockStatus(String sandboxId, String orderId) {
        return jdbc.sql("select status from mock_bybit_orders where sandbox_id = :id and order_id = :orderId")
                .param("id", sandboxId)
                .param("orderId", orderId)
                .query(Integer.class)
                .single();
    }

    private int countSandbox(String id) {
        return jdbc.sql("select count(*) from sandboxes where id = :id")
                .param("id", id)
                .query(Long.class)
                .single()
                .intValue();
    }

    private int creditCount(String sandboxId) {
        Long tables = jdbc.sql("""
                select count(*) from information_schema.tables
                where table_name = 'bank_credits'
                """)
                .query(Long.class)
                .single();
        if (tables == 0) {
            return 0;
        }
        return jdbc.sql("select count(*) from bank_credits where sandbox_id = :id")
                .param("id", sandboxId)
                .query(Long.class)
                .single()
                .intValue();
    }

    private JsonNode jdbcOrder(String sandboxId, String orderId) throws Exception {
        String row = jdbc.sql("""
                select json_build_object(
                    'state', state,
                    'bybitStatus', bybit_status,
                    'amountKobo', amount_kobo,
                    'createdAt', to_char(bybit_created_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"')
                )::text
                from orders where sandbox_id = :id and id = :orderId
                """)
                .param("id", sandboxId)
                .param("orderId", orderId)
                .query(String.class)
                .single();
        return json.readTree(row);
    }
}
