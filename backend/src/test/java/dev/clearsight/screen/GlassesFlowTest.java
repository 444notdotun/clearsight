package dev.clearsight.screen;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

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

import dev.clearsight.client.BybitClient;
import dev.clearsight.data.repository.MockBybitRepository;
import dev.clearsight.support.TestSecrets;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class GlassesFlowTest {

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

    private static final AtomicInteger IP = new AtomicInteger(20);
    private static final DateTimeFormatter WAT = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Africa/Lagos"));

    @Autowired
    TestRestTemplate rest;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    BybitClient bybit;
    @Autowired
    MockBybitRepository mockOrders;
    private final ObjectMapper json = new ObjectMapper();

    @AfterEach
    void cleanup() {
        jdbc.sql("delete from sandboxes").update();
        jdbc.sql("delete from pairings").update();
        jdbc.sql("delete from pair_starts").update();
        jdbc.sql("delete from pairing_failures").update();
        mockOrders.resetFinishAttempts();
    }

    @Test
    void ac35AndAc36CodeIsSingleUse() throws Exception {
        JsonNode sandbox = create();
        long started = System.nanoTime();
        JsonNode startedPair = pairStart();
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
        assertThat(startedPair.get("code").asText()).matches("\\d{6}");
        assertThat(startedPair.get("expiresInS").asInt()).isEqualTo(300);
        confirm(sandbox, startedPair.get("code").asText());
        JsonNode paired = poll(startedPair.get("pairingId").asText());
        assertThat(paired.get("status").asText()).isEqualTo("PAIRED");
        assertThat(paired.get("sessionToken").asText()).startsWith("st_");
        JsonNode again = poll(startedPair.get("pairingId").asText());
        assertThat(again.get("status").asText()).isEqualTo("CONSUMED");
        assertThat(again.has("sessionToken")).isFalse();
    }

    @Test
    void ac37ExpiredCodeAndLock() throws Exception {
        JsonNode sandbox = create();
        JsonNode pairing = pairStart();
        jdbc.sql("update pairings set expires_at = now() - interval '2 seconds' where id = :id")
                .param("id", UUID.fromString(pairing.get("pairingId").asText()))
                .update();
        ResponseEntity<String> expired = confirmRaw(sandbox, pairing.get("code").asText());
        assertThat(expired.getStatusCode()).isEqualTo(HttpStatus.GONE);
        assertThat(code(expired)).isEqualTo("PAIRING_EXPIRED");

        JsonNode live = pairStart();
        String wrong = "000000".equals(live.get("code").asText()) ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            ResponseEntity<String> miss = confirmRaw(sandbox, wrong);
            assertThat(miss.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }
        ResponseEntity<String> locked = confirmRaw(sandbox, wrong);
        assertThat(locked.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(code(locked)).isEqualTo("PAIRING_LOCKED");
    }

    @Test
    void ac38SecondPairingRevokesTheOldToken() throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, "1900000000000004821");
        String first = token(sandbox);
        String second = token(sandbox);
        ResponseEntity<String> revoked = exchange("/api/v1/screen", bearer(first), HttpMethod.GET, null);
        assertThat(revoked.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(code(revoked)).isEqualTo("SESSION_REVOKED");
        ResponseEntity<String> live = exchange("/api/v1/screen", bearer(second), HttpMethod.GET, null);
        assertThat(live.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void ac39AndAc42ScreenFollowsTheFocusedOrder() throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, "1900000000000004821");
        String token = token(sandbox);
        JsonNode first = screen(token);
        assertThat(first.get("orderId").asText()).isEqualTo("1900000000000004821");
        assertThat(first.get("screen").asText()).isEqualTo("S2");
        int version = first.get("version").asInt();
        int screenVersion = first.get("screenVersion").asInt();
        ResponseEntity<String> same = exchange("/api/v1/screen?since=" + version, bearer(token), HttpMethod.GET, null);
        assertThat(same.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        JsonNode down = input(token, first.get("orderId").asText(), screenVersion, "SWIPE_DOWN", null);
        assertThat(down.get("screen").get("orderId").asText()).isEqualTo("1900000000000004822");
        assertThat(down.get("screen").get("orderId").asText()).isNotEqualTo(first.get("orderId").asText());
        int otherVersion = jdbc.sql("""
                select screen_version from orders where sandbox_id = :id and id = '1900000000000004821'
                """)
                .param("id", sandbox.get("sandboxId").asText())
                .query(Integer.class)
                .single();
        jdbc.sql("""
                update orders set screen_version = screen_version + 1
                where sandbox_id = :id and id = '1900000000000004821'
                """)
                .param("id", sandbox.get("sandboxId").asText())
                .update();
        JsonNode stayed = screen(token);
        assertThat(stayed.get("orderId").asText()).isEqualTo("1900000000000004822");
        assertThat(stayed.get("screenVersion").asInt()).isNotEqualTo(otherVersion + 1);

        mark(sandbox, "1900000000000004822", "BLOCKED", "R2");
        JsonNode blocked = screen(token);
        assertThat(blocked.get("screen").asText()).isEqualTo("S4");
        assertThat(blocked.path("body").path("text").asText()).contains("NGN");
        assertThat(blocked.path("body").path("text").asText()).doesNotContain("₦");
    }

    @Test
    void ac43HoldReleasesOnce() throws Exception {
        Released released = releaseAfterHold(2100, 2100);
        assertThat(released.response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = json.readTree(released.response.getBody());
        assertThat(body.get("result").asText()).isEqualTo("RELEASED");
        assertThat(body.get("screen").get("screen").asText()).isEqualTo("S10");
        assertThat(orderState(released.sandbox, "1900000000000004821")).isEqualTo("RELEASED");
        assertThat(mockOrders.finishAttempts()).isEqualTo(1);
        assertThat(bybitStatus(released.sandbox, "1900000000000004821")).isEqualTo(50);
    }

    @Test
    void ac44ShortHoldDoesNotFinish() throws Exception {
        Released released = releaseAfterHold(1500, 1500);
        assertThat(released.response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(released.response)).isEqualTo("HOLD_TOO_SHORT");
        assertThat(detail(released.response)).contains("2000 ms required");
        assertThat(orderState(released.sandbox, "1900000000000004821")).isEqualTo("SAFE");
        assertThat(mockOrders.finishAttempts()).isZero();
        JsonNode back = screen(released.token);
        assertThat(back.get("screen").asText()).isEqualTo("S8");
    }

    @Test
    void ac45StaleScreenDoesNotFinish() throws Exception {
        Prepared prepared = prepareSafe();
        input(prepared.token, prepared.orderId, prepared.screenVersion, "LONG_PRESS_START", null);
        agePress(prepared.sandbox, 2100);
        ResponseEntity<String> response = postInput(
                prepared.token, prepared.orderId, prepared.screenVersion + 3, "LONG_PRESS_END", 2100L);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(response)).isEqualTo("STALE_SCREEN");
        assertThat(mockOrders.finishAttempts()).isZero();
    }

    @Test
    void ac46ConcurrentReleasesFinishOnce() throws Exception {
        Prepared prepared = prepareSafe();
        input(prepared.token, prepared.orderId, prepared.screenVersion, "LONG_PRESS_START", null);
        agePress(prepared.sandbox, 2100);
        ExecutorService pool = Executors.newFixedThreadPool(5);
        CountDownLatch latch = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            futures.add(pool.submit(() -> {
                latch.await();
                return postInput(prepared.token, prepared.orderId, prepared.screenVersion, "LONG_PRESS_END", 2100L)
                        .getStatusCode().value();
            }));
        }
        latch.countDown();
        int ok = 0;
        int conflict = 0;
        for (Future<Integer> future : futures) {
            int status = future.get();
            if (status == 200) {
                ok++;
            }
            if (status == 409) {
                conflict++;
            }
        }
        pool.shutdownNow();
        assertThat(ok).isEqualTo(1);
        assertThat(conflict).isEqualTo(4);
        assertThat(mockOrders.finishAttempts()).isEqualTo(1);
        assertThat(orderState(prepared.sandbox, prepared.orderId)).isEqualTo("RELEASED");
    }

    @Test
    void ac47TimeoutAfterCompletionDoesNotFinishTwice() throws Exception {
        Prepared prepared = prepareSafe();
        bybit.timeoutAfterNextFinish();
        input(prepared.token, prepared.orderId, prepared.screenVersion, "LONG_PRESS_START", null);
        agePress(prepared.sandbox, 2100);
        ResponseEntity<String> response = postInput(prepared.token, prepared.orderId, prepared.screenVersion, "LONG_PRESS_END", 2100L);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(orderState(prepared.sandbox, prepared.orderId)).isEqualTo("RELEASED");
        assertThat(mockOrders.finishAttempts()).isEqualTo(1);
    }

    @Test
    void ac48ConfirmExpiresWithoutFinish() throws Exception {
        Prepared prepared = prepareSafe();
        JsonNode armed = input(prepared.token, prepared.orderId, prepared.screenVersion, "CLICK", null);
        assertThat(armed.get("result").asText()).isEqualTo("ARMED");
        assertThat(armed.get("screen").get("screen").asText()).isEqualTo("S8c");
        Instant until = jdbc.sql("""
                select armed_until from device_sessions where sandbox_id = :id and revoked_at is null
                """)
                .param("id", prepared.sandbox.get("sandboxId").asText())
                .query((rs, row) -> rs.getTimestamp(1).toInstant())
                .single();
        assertThat(Duration.between(Instant.now(), until).toSeconds()).isBetween(3L, 6L);
        jdbc.sql("""
                update device_sessions set armed_until = now() - interval '1 second'
                where sandbox_id = :id and revoked_at is null
                """)
                .param("id", prepared.sandbox.get("sandboxId").asText())
                .update();
        ResponseEntity<String> late = postInput(prepared.token, prepared.orderId, prepared.screenVersion, "CLICK", null);
        assertThat(late.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(late)).isEqualTo("CONFIRM_EXPIRED");
        assertThat(mockOrders.finishAttempts()).isZero();
        assertThat(orderState(prepared.sandbox, prepared.orderId)).isEqualTo("SAFE");
    }

    @Test
    void ac49BlockedAndReviewDoNotFinish() throws Exception {
        Prepared review = prepare("1900000000000004823", "REVIEW", "R2");
        ResponseEntity<String> held = postInput(review.token, review.orderId, review.screenVersion, "LONG_PRESS_END", 2100L);
        assertThat(held.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(held)).isEqualTo("NOT_RELEASABLE");
        ResponseEntity<String> first = postInput(review.token, review.orderId, review.screenVersion, "CLICK", null);
        ResponseEntity<String> second = postInput(review.token, review.orderId, review.screenVersion, "CLICK", null);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(messages(review.sandbox, review.orderId)).isZero();

        Prepared blocked = prepare("1900000000000004821", "BLOCKED", "R2");
        ResponseEntity<String> blockedHold = postInput(blocked.token, blocked.orderId, blocked.screenVersion, "LONG_PRESS_END", 2100L);
        assertThat(code(blockedHold)).isEqualTo("NOT_RELEASABLE");
        JsonNode notice = input(blocked.token, blocked.orderId, blocked.screenVersion, "CLICK", null);
        assertThat(notice.get("result").asText()).isEqualTo("NOTICE_SENT");
        assertThat(notice.get("screen").get("screen").asText()).isEqualTo("S4b");
        JsonNode repeat = input(blocked.token, blocked.orderId, notice.get("screen").get("screenVersion").asInt(), "CLICK", null);
        assertThat(repeat.get("result").asText()).isEqualTo("IGNORED");
        assertThat(messages(blocked.sandbox, blocked.orderId)).isEqualTo(1);
        assertThat(mockOrders.finishAttempts()).isZero();
    }

    @Test
    void ac50AndAc51NoticeIsOncePerMinute() throws Exception {
        Prepared blocked = prepare("1900000000000004821", "BLOCKED", "R2");
        JsonNode notice = input(blocked.token, blocked.orderId, blocked.screenVersion, "CLICK", null);
        assertThat(notice.get("screen").get("screen").asText()).isEqualTo("S4b");
        assertThat(notice.get("screen").path("body").path("text").asText()).contains("Notice sent");
        Instant sent = jdbc.sql("""
                select notice_sent_at from orders where sandbox_id = :id and id = :order
                """)
                .param("id", blocked.sandbox.get("sandboxId").asText())
                .param("order", blocked.orderId)
                .query((rs, row) -> rs.getTimestamp(1).toInstant())
                .single();
        assertThat(notice.get("screen").path("body").path("text").asText()).contains(WAT.format(sent));
        Long audits = jdbc.sql("""
                select count(*) from audit_log
                where sandbox_id = :id and order_id = :order and event = 'NOTICE_SENT'
                """)
                .param("id", blocked.sandbox.get("sandboxId").asText())
                .param("order", blocked.orderId)
                .query(Long.class)
                .single();
        assertThat(audits).isEqualTo(1);
        assertThat(messages(blocked.sandbox, blocked.orderId)).isEqualTo(1);

        jdbc.sql("""
                update orders set notice_sent_at = now() - interval '20 seconds'
                where sandbox_id = :id and id = :order
                """)
                .param("id", blocked.sandbox.get("sandboxId").asText())
                .param("order", blocked.orderId)
                .update();
        JsonNode again = input(blocked.token, blocked.orderId, notice.get("screen").get("screenVersion").asInt(), "CLICK", null);
        assertThat(again.get("result").asText()).isEqualTo("IGNORED");
        assertThat(messages(blocked.sandbox, blocked.orderId)).isEqualTo(1);
    }

    @Test
    void ac52SafeAndReviewSendNoNotice() throws Exception {
        Prepared safe = prepareSafe();
        JsonNode armed = input(safe.token, safe.orderId, safe.screenVersion, "CLICK", null);
        assertThat(armed.get("result").asText()).isEqualTo("ARMED");
        assertThat(messages(safe.sandbox, safe.orderId)).isZero();

        Prepared review = prepare("1900000000000004823", "REVIEW", "R2");
        ResponseEntity<String> refused = postInput(review.token, review.orderId, review.screenVersion, "CLICK", null);
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(messages(review.sandbox, review.orderId)).isZero();
    }

    @Test
    void ac53AndAc54AuditChainDetectsTampering() throws Exception {
        Released released = releaseAfterHold(2100, 2100);
        JsonNode audit = audit(released.sandbox, "1900000000000004821");
        assertThat(audit.get("valid").asBoolean()).isTrue();
        assertThat(audit.get("entries").asInt()).isPositive();
        assertThat(audit.get("headHash").asText()).hasSize(64);

        jdbc.sql("""
                update audit_log set data = '{"tampered":true}'::jsonb
                where sandbox_id = :id and order_id = '1900000000000004821' and seq = 1
                """)
                .param("id", released.sandbox.get("sandboxId").asText())
                .update();
        JsonNode broken = audit(released.sandbox, "1900000000000004821");
        assertThat(broken.get("valid").asBoolean()).isFalse();
        assertThat(broken.get("firstBadSeq").asInt()).isEqualTo(1);
    }

    @Test
    void ac74AnotherOrdersEventDoesNotStaleTheHold() throws Exception {
        Prepared prepared = prepareSafe();
        jdbc.sql("""
                update orders set screen_version = screen_version + 4
                where sandbox_id = :id and id = '1900000000000004822'
                """)
                .param("id", prepared.sandbox.get("sandboxId").asText())
                .update();
        input(prepared.token, prepared.orderId, prepared.screenVersion, "LONG_PRESS_START", null);
        agePress(prepared.sandbox, 2100);
        ResponseEntity<String> response = postInput(
                prepared.token, prepared.orderId, prepared.screenVersion, "LONG_PRESS_END", 2100L);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(code(response)).isNotEqualTo("STALE_SCREEN");
        assertThat(orderState(prepared.sandbox, prepared.orderId)).isEqualTo("RELEASED");
    }

    @Test
    void twoPressesReleaseAndDoubleClickCancels() throws Exception {
        Prepared prepared = prepareSafe();
        input(prepared.token, prepared.orderId, prepared.screenVersion, "CLICK", null);
        ResponseEntity<String> cancelled = postInput(prepared.token, prepared.orderId, prepared.screenVersion, "DOUBLE_CLICK", null);
        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(cancelled.getBody()).get("result").asText()).isEqualTo("CANCELLED");
        assertThat(mockOrders.finishAttempts()).isZero();

        input(prepared.token, prepared.orderId, prepared.screenVersion, "CLICK", null);
        JsonNode released = input(prepared.token, prepared.orderId, prepared.screenVersion, "CLICK", null);
        assertThat(released.get("result").asText()).isEqualTo("RELEASED");
        assertThat(released.get("screen").get("screen").asText()).isEqualTo("S10");
        assertThat(mockOrders.finishAttempts()).isEqualTo(1);
    }

    @Test
    void pairStartIsLimited() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Forwarded-For", "203.0.113.9");
        for (int i = 0; i < 10; i++) {
            ResponseEntity<String> response = rest.exchange("/api/v1/pair/start", HttpMethod.POST, new HttpEntity<>(headers), String.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        }
        ResponseEntity<String> limited = rest.exchange("/api/v1/pair/start", HttpMethod.POST, new HttpEntity<>(headers), String.class);
        assertThat(limited.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    private Released releaseAfterHold(int serverMs, int clientMs) throws Exception {
        Prepared prepared = prepareSafe();
        input(prepared.token, prepared.orderId, prepared.screenVersion, "LONG_PRESS_START", null);
        agePress(prepared.sandbox, serverMs);
        ResponseEntity<String> response = postInput(prepared.token, prepared.orderId, prepared.screenVersion, "LONG_PRESS_END", (long) clientMs);
        return new Released(prepared.sandbox, prepared.token, response);
    }

    private Prepared prepareSafe() throws Exception {
        return prepare("1900000000000004821", "SAFE", null);
    }

    private Prepared prepare(String orderId, String state, String reason) throws Exception {
        JsonNode sandbox = create();
        awaitOrder(sandbox, orderId);
        mark(sandbox, orderId, state, reason);
        if ("SAFE".equals(state)) {
            jdbc.sql("update mock_bybit_orders set status = 20 where sandbox_id = :id and order_id = :order")
                    .param("id", sandbox.get("sandboxId").asText())
                    .param("order", orderId)
                    .update();
            jdbc.sql("update orders set bybit_status = 20 where sandbox_id = :id and id = :order")
                    .param("id", sandbox.get("sandboxId").asText())
                    .param("order", orderId)
                    .update();
        }
        String token = token(sandbox);
        JsonNode shown = screen(token);
        if (!orderId.equals(shown.get("orderId").asText())) {
            input(token, shown.get("orderId").asText(), shown.get("screenVersion").asInt(), "SWIPE_DOWN", null);
            shown = screen(token);
        }
        int guard = 0;
        while (!orderId.equals(shown.get("orderId").asText()) && guard < 6) {
            input(token, shown.get("orderId").asText(), shown.get("screenVersion").asInt(), "SWIPE_DOWN", null);
            shown = screen(token);
            guard++;
        }
        assertThat(shown.get("orderId").asText()).isEqualTo(orderId);
        return new Prepared(sandbox, token, orderId, shown.get("screenVersion").asInt());
    }

    private void mark(JsonNode sandbox, String orderId, String state, String reason) {
        jdbc.sql("""
                update orders set state = :state, state_reason = :reason, screen_version = screen_version + 1
                where sandbox_id = :id and id = :order
                """)
                .param("state", state)
                .param("reason", reason, java.sql.Types.VARCHAR)
                .param("id", sandbox.get("sandboxId").asText())
                .param("order", orderId)
                .update();
    }

    private void agePress(JsonNode sandbox, int millis) {
        jdbc.sql("""
                update device_sessions
                set press_started_at = clock_timestamp() - make_interval(secs => :seconds)
                where sandbox_id = :id and revoked_at is null
                """)
                .param("seconds", millis / 1000.0)
                .param("id", sandbox.get("sandboxId").asText())
                .update();
    }

    private String token(JsonNode sandbox) throws Exception {
        JsonNode pairing = pairStart();
        confirm(sandbox, pairing.get("code").asText());
        return poll(pairing.get("pairingId").asText()).get("sessionToken").asText();
    }

    private JsonNode screen(String token) throws Exception {
        ResponseEntity<String> response = exchange("/api/v1/screen", bearer(token), HttpMethod.GET, null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return json.readTree(response.getBody());
    }

    private JsonNode input(String token, String orderId, int screenVersion, String action, Long hold) throws Exception {
        ResponseEntity<String> response = postInput(token, orderId, screenVersion, action, hold);
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(response.getBody());
    }

    private ResponseEntity<String> postInput(String token, String orderId, int screenVersion, String action, Long hold) throws Exception {
        ObjectNode body = json.createObjectNode();
        body.put("orderId", orderId);
        body.put("screenVersion", screenVersion);
        body.put("action", action);
        if (hold != null) {
            body.put("clientHoldMs", hold);
        }
        return exchange("/api/v1/input", bearer(token), HttpMethod.POST, body.toString());
    }

    private JsonNode audit(JsonNode sandbox, String orderId) throws Exception {
        ResponseEntity<String> response = exchange(
                "/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/orders/" + orderId + "/audit",
                auth(sandbox),
                HttpMethod.GET,
                null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return json.readTree(response.getBody());
    }

    private JsonNode pairStart() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Forwarded-For", "203.0.113." + IP.getAndIncrement());
        ResponseEntity<String> response = rest.exchange("/api/v1/pair/start", HttpMethod.POST, new HttpEntity<>(headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(response.getBody());
    }

    private void confirm(JsonNode sandbox, String code) throws Exception {
        ResponseEntity<String> response = confirmRaw(sandbox, code);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private ResponseEntity<String> confirmRaw(JsonNode sandbox, String code) {
        ObjectNode body = json.createObjectNode();
        body.put("code", code);
        return exchange("/api/v1/sandboxes/" + sandbox.get("sandboxId").asText() + "/pair", auth(sandbox), HttpMethod.POST, body.toString());
    }

    private JsonNode poll(String pairingId) throws Exception {
        ResponseEntity<String> response = rest.getForEntity("/api/v1/pair/" + pairingId, String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return json.readTree(response.getBody());
    }

    private JsonNode create() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Forwarded-For", "203.0.113." + IP.getAndIncrement());
        ResponseEntity<String> response = rest.exchange("/api/v1/sandboxes", HttpMethod.POST, new HttpEntity<>(headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(response.getBody());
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

    private String orderState(JsonNode sandbox, String orderId) {
        return jdbc.sql("select state from orders where sandbox_id = :id and id = :order")
                .param("id", sandbox.get("sandboxId").asText())
                .param("order", orderId)
                .query(String.class)
                .single();
    }

    private int bybitStatus(JsonNode sandbox, String orderId) {
        return jdbc.sql("select status from mock_bybit_orders where sandbox_id = :id and order_id = :order")
                .param("id", sandbox.get("sandboxId").asText())
                .param("order", orderId)
                .query(Integer.class)
                .single();
    }

    private int messages(JsonNode sandbox, String orderId) {
        return jdbc.sql("select count(*) from mock_bybit_messages where sandbox_id = :id and order_id = :order")
                .param("id", sandbox.get("sandboxId").asText())
                .param("order", orderId)
                .query(Long.class)
                .single()
                .intValue();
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

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        return headers;
    }

    private String code(ResponseEntity<String> response) throws Exception {
        return json.readTree(response.getBody()).path("code").asText();
    }

    private String detail(ResponseEntity<String> response) throws Exception {
        return json.readTree(response.getBody()).path("detail").asText();
    }

    private record Prepared(JsonNode sandbox, String token, String orderId, int screenVersion) {
    }

    private record Released(JsonNode sandbox, String token, ResponseEntity<String> response) {
    }
}
