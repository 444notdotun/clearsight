package dev.clearsight.bank;

import dev.clearsight.service.BankWebhookService;
import dev.clearsight.crypto.WebhookSignatures;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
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
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dev.clearsight.service.impl.OrderPoller;
import dev.clearsight.data.model.DemoFixtures;
import dev.clearsight.support.TestSecrets;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class BankRulesTest {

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
    BankWebhookService webhooks;
    @Autowired
    OrderPoller poller;
    @LocalServerPort
    int port;

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newHttpClient();

    @AfterEach
    void cleanup() {
        jdbc.sql("delete from sandboxes").update();
    }

    @Test
    void ac16StoresTheExactSignedBytes() throws Exception {
        JsonNode sandbox = create();
        byte[] body = payload(sandbox.get("sandboxId").asText(), "SIM_EXACT_01", "sess-exact", 1_000_00, "DEMO SENDER", "payment", Instant.now());
        String header = sign(body);
        HttpResponse<String> status = post(body, header);
        assertThat(status.statusCode()).isEqualTo(200);
        byte[] stored = jdbc.sql("select raw_body from bank_credits where reference = 'SIM_EXACT_01'")
                .query(byte[].class).single();
        assertThat(stored).isEqualTo(body);
    }

    @Test
    void ac17RejectsBadSignaturesWithoutStoring() throws Exception {
        JsonNode sandbox = create();
        byte[] body = payload(sandbox.get("sandboxId").asText(), "SIM_BAD_01", "sess-bad", 100, "DEMO SENDER", "payment", Instant.now());
        String header = sign(body);
        String flipped = header.substring(0, header.length() - 1) + (header.endsWith("0") ? "1" : "0");
        assertThat(post(body, flipped).statusCode()).isEqualTo(401);
        byte[] tampered = body.clone();
        tampered[tampered.length - 2] ^= 1;
        assertThat(post(tampered, header).statusCode()).isEqualTo(401);
        assertThat(post(body, header.replace(keyId(), "whk_other")).statusCode()).isEqualTo(401);
        assertThat(post(body, null).statusCode()).isEqualTo(401);
        assertThat(post(body, "t=" + Instant.now().getEpochSecond() + ",v1=" + keyId() + ":zz").statusCode()).isEqualTo(401);
        String stale = WebhookSignatures.sign(secret(), keyId(), Instant.now().getEpochSecond() - 301, body);
        assertThat(post(staleBody(body), stale).statusCode()).isEqualTo(401);
        Long rows = jdbc.sql("select count(*) from bank_credits where reference = 'SIM_BAD_01'").query(Long.class).single();
        assertThat(rows).isZero();
    }

    @Test
    void ac18DuplicateReferenceDoesNotRunRulesAgain() throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, "1900000000000004821", "AWAITING_PAYMENT");
        byte[] body = payload(sandbox.get("sandboxId").asText(), "SIM_DUP_01", "sess-dup", 18_600_000,
                "ADEBAYO OLUWASEUN KEHINDE", "payment", Instant.now());
        String header = sign(body);
        HttpResponse<String> first = post(body, header);
        assertThat(first.statusCode()).isEqualTo(200);
        awaitOrder(sandbox, "1900000000000004821", "SAFE");
        int verdicts = verdicts(sandbox, "1900000000000004821");
        HttpResponse<String> second = post(body, header);
        assertThat(second.statusCode()).isEqualTo(200);
        assertThat(json.readTree(second.body()).get("duplicate").asBoolean()).isTrue();
        assertThat(verdicts(sandbox, "1900000000000004821")).isEqualTo(verdicts);
        Long rows = jdbc.sql("select count(*) from bank_credits where reference = 'SIM_DUP_01'").query(Long.class).single();
        assertThat(rows).isEqualTo(1);
    }

    @Test
    void ac19OversizedBodyStoresNothing() throws Exception {
        byte[] body = new byte[BankWebhookService.MAX_BYTES + 1];
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/webhooks/bank"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(jdbc.sql("select count(*) from bank_credits").query(Long.class).single()).isZero();
    }

    @Test
    void ac20AndAc22CreditBecomesAVerdict() throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, "1900000000000004821", "AWAITING_PAYMENT");
        ResponseEntity<String> response = send(sandbox, "ADEBAYO OLUWASEUN KEHINDE", 18_600_000, "payment", null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        JsonNode body = json.readTree(response.getBody());
        assertThat(body.get("reference").asText()).startsWith("SIM_");
        assertThat(body.get("webhookStatus").asInt()).isEqualTo(200);
        JsonNode order = awaitOrder(sandbox, "1900000000000004821", "SAFE");
        assertThat(order.get("nameScore").decimalValue()).isEqualByComparingTo("1.000");
        assertThat(verdicts(sandbox, "1900000000000004821")).isEqualTo(1);
    }

    @Test
    void ac21RejectsBadSenderNames() throws Exception {
        JsonNode sandbox = create();
        assertThat(code(send(sandbox, "A".repeat(81), 100, "payment", null))).isEqualTo("VALIDATION_FAILED");
        assertThat(detail(send(sandbox, "CHIDI <OKAFOR>", 100, "payment", null))).contains("senderName");
        assertThat(detail(send(sandbox, "CHIDI 2", 100, "payment", null))).contains("senderName");
    }

    @Test
    void ac23AmbiguousAmountStaysUnbound() throws Exception {
        JsonNode sandbox = create();
        postOrder(sandbox, "1900000000000006101", "50000.00");
        postOrder(sandbox, "1900000000000006102", "50000.00");
        awaitOrder(sandbox, "1900000000000006101", "AWAITING_PAYMENT");
        awaitOrder(sandbox, "1900000000000006102", "AWAITING_PAYMENT");
        send(sandbox, "DEMO BUYER", 5_000_000, "payment", null);
        awaitOrder(sandbox, "1900000000000006101", "REVIEW");
        JsonNode second = awaitOrder(sandbox, "1900000000000006102", "REVIEW");
        assertThat(second.get("reason").asText()).isEqualTo("AMBIGUOUS_AMOUNT");
        assertThat(state(sandbox).get("unboundCredits").size()).isGreaterThan(0);
    }

    @Test
    void ac24UnknownAmountIsListedAndChangesNothing() throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, "1900000000000004822", "AWAITING_PAYMENT");
        String before = state(sandbox).toString();
        send(sandbox, "DEMO BUYER", 50_000, "payment", null);
        long deadline = System.nanoTime() + Duration.ofSeconds(1).toNanos();
        JsonNode unbound = null;
        while (System.nanoTime() < deadline) {
            unbound = state(sandbox).get("unboundCredits");
            if (unbound.size() > 0) {
                break;
            }
            Thread.sleep(30);
        }
        assertThat(unbound).isNotNull();
        assertThat(unbound.size()).isGreaterThan(0);
        assertThat(awaitOrder(sandbox, "1900000000000004822", "AWAITING_PAYMENT").get("state").asText())
                .isEqualTo("AWAITING_PAYMENT");
        assertThat(before).contains("AWAITING_PAYMENT");
    }

    @Test
    void ac25ShortCreditOn4824IsBlockedForAmount() throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, "1900000000000004824", "BUYER_MARKED_PAID");
        send(sandbox, "IBRAHIM MUSA BELLO", 22_650_000, "TRUSTED SUPPLIES", null);
        JsonNode order = awaitOrder(sandbox, "1900000000000004824", "BLOCKED");
        assertThat(order.get("reason").asText()).isEqualTo("R1");
        String checks = checks(sandbox, "1900000000000004824");
        assertThat(checks).contains("R1", "FAIL");
    }

    @Test
    void resendKeepsPaidAtAndSessionAndFailsR4() throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, "1900000000000004825", "AWAITING_PAYMENT");
        send(sandbox, null, null, null, DemoFixtures.ORDER_4790_REFERENCE);
        JsonNode order = awaitOrder(sandbox, "1900000000000004825", "BLOCKED");
        assertThat(order.get("reason").asText()).isEqualTo("R3");
        String row = jdbc.sql("""
                select json_build_object(
                    'session', session_id,
                    'paidAt', to_char(paid_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"'),
                    'amount', amount_kobo,
                    'sender', sender_name
                )::text
                from bank_credits
                where sandbox_id = :id and reference <> :seed
                """)
                .param("id", sandbox.get("sandboxId").asText())
                .param("seed", DemoFixtures.ORDER_4790_REFERENCE)
                .query(String.class)
                .single();
        JsonNode copied = json.readTree(row);
        assertThat(copied.get("session").asText()).isEqualTo(DemoFixtures.ORDER_4790_SESSION);
        assertThat(copied.get("paidAt").asText()).isEqualTo("2026-11-24T09:20:00Z");
        assertThat(copied.get("amount").asLong()).isEqualTo(12_400_000L);
        assertThat(copied.get("sender").asText()).isEqualTo("FOLASADE TEMITOPE ADEYEMI");
        assertThat(checks(sandbox, "1900000000000004825")).contains("R4", "FAIL");
    }

    @Test
    void seeded4790CreditReverifiesAndIsAudited() throws Exception {
        JsonNode sandbox = create();
        String id = sandbox.get("sandboxId").asText();
        byte[] raw = jdbc.sql("""
                select raw_body from bank_credits where sandbox_id = :id and reference = :reference
                """)
                .param("id", id)
                .param("reference", DemoFixtures.ORDER_4790_REFERENCE)
                .query(byte[].class)
                .single();
        String header = jdbc.sql("""
                select signature_header from bank_credits where sandbox_id = :id and reference = :reference
                """)
                .param("id", id)
                .param("reference", DemoFixtures.ORDER_4790_REFERENCE)
                .query(String.class)
                .single();
        assertThat(webhooks.reverify(raw, header)).isTrue();
        Long seeded = jdbc.sql("""
                select count(*) from audit_log
                where sandbox_id = :id and order_id = :orderId and event = 'SEEDED'
                """)
                .param("id", id)
                .param("orderId", DemoFixtures.ORDER_4790)
                .query(Long.class)
                .single();
        assertThat(seeded).isEqualTo(1);
        Long bound = jdbc.sql("""
                select count(*) from bank_credits
                where sandbox_id = :id and reference = :reference and bound_order_id = :orderId
                """)
                .param("id", id)
                .param("reference", DemoFixtures.ORDER_4790_REFERENCE)
                .param("orderId", DemoFixtures.ORDER_4790)
                .query(Long.class)
                .single();
        assertThat(bound).isEqualTo(1);
    }

    @Test
    void ac32NonSafeReleaseIsRefused() throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, "1900000000000004821", "AWAITING_PAYMENT");
        ResponseEntity<String> response = exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/orders/1900000000000004821/release",
                auth(sandbox));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(response.getBody()).get("code").asText()).isEqualTo("NOT_RELEASABLE");
    }

    @Test
    void ac33SecondCreditClearsTheOrderAndKeepsTheFirstFlagged() throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, "1900000000000004821", "AWAITING_PAYMENT");
        send(sandbox, "CHIDI OKAFOR", 18_600_000, "payment", null);
        awaitOrder(sandbox, "1900000000000004821", "BLOCKED");
        send(sandbox, "ADEBAYO OLUWASEUN KEHINDE", 18_600_000, "payment", null);
        JsonNode order = awaitOrder(sandbox, "1900000000000004821", "SAFE");
        assertThat(order.get("state").asText()).isEqualTo("SAFE");
        Long flagged = jdbc.sql("""
                select count(*) from verdicts v
                join bank_credits c on c.id = v.credit_id
                where v.sandbox_id = :id and v.order_id = '1900000000000004821'
                  and v.outcome = 'BLOCKED' and c.sender_name = 'CHIDI OKAFOR'
                """)
                .param("id", sandbox.get("sandboxId").asText())
                .query(Long.class)
                .single();
        assertThat(flagged).isEqualTo(1);
    }

    @Test
    void ac34CancellationLeavesTheRotation() throws Exception {
        JsonNode sandbox = create();
        String id = sandbox.get("sandboxId").asText();
        awaitOrder(sandbox, "1900000000000004821", "AWAITING_PAYMENT");
        jdbc.sql("update mock_bybit_orders set status = 40 where sandbox_id = :id and order_id = '1900000000000004821'")
                .param("id", id)
                .update();
        poller.poll(id);
        JsonNode order = awaitOrder(sandbox, "1900000000000004821", "CLOSED");
        assertThat(order.get("inRotation").asBoolean()).isFalse();
    }

    @Test
    void ac73ExternalCompletionFromReviewShowsS10b() throws Exception {
        JsonNode sandbox = create();
        String id = sandbox.get("sandboxId").asText();
        awaitOrder(sandbox, "1900000000000004823", "AWAITING_PAYMENT");
        send(sandbox, "A. O. KEHINDE", 7_750_000, "payment", null);
        awaitOrder(sandbox, "1900000000000004823", "REVIEW");
        jdbc.sql("update mock_bybit_orders set status = 50 where sandbox_id = :id and order_id = '1900000000000004823'")
                .param("id", id)
                .update();
        poller.poll(id);
        JsonNode order = awaitOrder(sandbox, "1900000000000004823", "RELEASED_EXTERNALLY");
        assertThat(order.get("screen").asText()).isEqualTo("S10b");
        Long audited = jdbc.sql("""
                select count(*) from audit_log
                where sandbox_id = :id and order_id = '1900000000000004823' and event = 'STATE'
                """)
                .param("id", id)
                .query(Long.class)
                .single();
        assertThat(audited).isGreaterThan(0);
        Long finishes = jdbc.sql("""
                select count(*) from audit_log
                where sandbox_id = :id and order_id = '1900000000000004823' and event = 'FINISH'
                """)
                .param("id", id)
                .query(Long.class)
                .single();
        assertThat(finishes).isZero();
    }

    private JsonNode create() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Forwarded-For", "198.51.100." + IP.getAndIncrement());
        ResponseEntity<String> response = rest.exchange("/api/v1/sandboxes", HttpMethod.POST, new HttpEntity<>(headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(response.getBody());
    }

    private ResponseEntity<String> send(JsonNode sandbox, String sender, Integer amount, String narration, String resend) throws Exception {
        ObjectNode body = json.createObjectNode();
        if (sender != null) {
            body.put("senderName", sender);
        }
        if (amount != null) {
            body.put("amountKobo", amount);
        }
        if (narration != null) {
            body.put("narration", narration);
        }
        if (resend != null) {
            body.put("resendOfReference", resend);
        }
        HttpHeaders headers = auth(sandbox);
        return rest.exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/bank-credits",
                HttpMethod.POST,
                new HttpEntity<>(body.toString(), headers),
                String.class);
    }

    private void postOrder(JsonNode sandbox, String orderId, String amount) {
        ObjectNode body = json.createObjectNode();
        body.put("orderId", orderId);
        body.put("buyerRealName", "DEMO BUYER");
        body.put("quantity", "1");
        body.put("amount", amount);
        HttpHeaders headers = auth(sandbox);
        ResponseEntity<String> response = rest.exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/orders",
                HttpMethod.POST,
                new HttpEntity<>(body.toString(), headers),
                String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private JsonNode awaitOrder(JsonNode sandbox, String orderId, String state) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
        while (System.nanoTime() < deadline) {
            for (JsonNode order : state(sandbox).get("orders")) {
                if (!orderId.equals(order.get("orderId").asText())) {
                    continue;
                }
                if (state == null || state.equals(order.get("state").asText())) {
                    return order;
                }
            }
            Thread.sleep(40);
        }
        throw new AssertionError("timed out waiting for " + orderId + " " + state);
    }

    private JsonNode state(JsonNode sandbox) throws Exception {
        ResponseEntity<String> response = rest.exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/state",
                HttpMethod.GET,
                new HttpEntity<>(auth(sandbox)),
                String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return json.readTree(response.getBody());
    }

    private HttpHeaders auth(JsonNode sandbox) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(sandbox.get("sandboxToken").asText());
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        return headers;
    }

    private ResponseEntity<String> exchange(String path, HttpHeaders headers) {
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(headers), String.class);
    }

    private int verdicts(JsonNode sandbox, String orderId) {
        return jdbc.sql("select count(*) from verdicts where sandbox_id = :id and order_id = :orderId")
                .param("id", sandbox.get("sandboxId").asText())
                .param("orderId", orderId)
                .query(Long.class)
                .single()
                .intValue();
    }

    private String checks(JsonNode sandbox, String orderId) {
        return jdbc.sql("""
                select checks::text from verdicts
                where sandbox_id = :id and order_id = :orderId
                order by created_at desc limit 1
                """)
                .param("id", sandbox.get("sandboxId").asText())
                .param("orderId", orderId)
                .query(String.class)
                .single();
    }

    private String code(ResponseEntity<String> response) throws Exception {
        return json.readTree(response.getBody()).path("code").asText();
    }

    private String detail(ResponseEntity<String> response) throws Exception {
        return json.readTree(response.getBody()).path("detail").asText();
    }

    private byte[] payload(String sandboxId, String reference, String session, long amount, String sender, String narration, Instant paidAt) throws Exception {
        ObjectNode root = json.createObjectNode();
        root.put("event", "charge.success");
        ObjectNode data = root.putObject("data");
        data.put("reference", reference);
        data.put("amount", amount);
        data.put("paid_at", paidAt.toString());
        data.putObject("authorization").put("sender_name", sender).put("narration", narration);
        data.putObject("metadata").put("sandbox_id", sandboxId).put("session_id", session).put("simulated", true);
        return json.writeValueAsBytes(root);
    }

    private String sign(byte[] body) {
        return WebhookSignatures.sign(secret(), keyId(), Instant.now().getEpochSecond(), body);
    }

    private HttpResponse<String> post(byte[] body, String header) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/webhooks/bank"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        if (header != null) {
            builder.header("Paystack-Signature", header);
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private byte[] staleBody(byte[] body) {
        return body;
    }

    private String secret() {
        String value = System.getenv("BANK_WEBHOOK_SIGNING_SECRET");
        return value != null ? value : System.getProperty("BANK_WEBHOOK_SIGNING_SECRET");
    }

    private String keyId() {
        String value = System.getenv("BANK_WEBHOOK_KEY_ID");
        if (value != null) {
            return value;
        }
        value = System.getProperty("BANK_WEBHOOK_KEY_ID");
        return value != null ? value : "whk_demo1";
    }
}
