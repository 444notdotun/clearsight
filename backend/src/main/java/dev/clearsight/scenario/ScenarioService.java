package dev.clearsight.scenario;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import dev.clearsight.api.ApiException;
import dev.clearsight.bank.BankAlertService;
import dev.clearsight.jdbc.SqlTime;
import dev.clearsight.pairing.DeviceSessions;
import dev.clearsight.sandbox.DemoFixtures;
import dev.clearsight.sandbox.SandboxService;
import dev.clearsight.screen.ScreenCopy;

@Service
public class ScenarioService {

    private static final Logger log = LoggerFactory.getLogger(ScenarioService.class);
    static final List<String> ORDER = List.of(
            "buyer-says-paid",
            "name-mismatch",
            "legit-payment",
            "close-match",
            "short-payment",
            "reused-payment");

    private final JdbcClient jdbc;
    private final SandboxService sandboxes;
    private final BankAlertService alerts;
    private final DeviceSessions sessions;
    private final ConcurrentHashMap<String, String> running = new ConcurrentHashMap<>();

    public ScenarioService(
            JdbcClient jdbc,
            SandboxService sandboxes,
            BankAlertService alerts,
            DeviceSessions sessions) {
        this.jdbc = jdbc;
        this.sandboxes = sandboxes;
        this.alerts = alerts;
        this.sessions = sessions;
    }

    public Map<String, Object> run(String sandboxId, String name, Instant now) {
        int index = ORDER.indexOf(name);
        if (index < 0) {
            throw ApiException.validation("scenario");
        }
        if (finished(sandboxId, name)) {
            throw ApiException.scenarioAlreadyRun();
        }
        if (running.putIfAbsent(sandboxId, name) != null) {
            throw ApiException.scenarioBusy();
        }
        try {
            for (int earlier = 0; earlier < index; earlier++) {
                if (!finished(sandboxId, ORDER.get(earlier))) {
                    throw ApiException.scenarioOutOfOrder();
                }
            }
            pause();
            Shot shot = switch (name) {
                case "buyer-says-paid" -> buyerSaysPaid(sandboxId, now);
                case "name-mismatch" -> credit(sandboxId, "CHIDI OKAFOR", 18_600_000L, "1900000000000004821", "BLOCKED", "R2");
                case "legit-payment" -> credit(sandboxId, "EZE NGOZI A.", 15_500_000L, "1900000000000004822", "SAFE", null);
                case "close-match" -> credit(sandboxId, "A. O. KEHINDE", 7_750_000L, "1900000000000004823", "REVIEW", "R2");
                case "short-payment" -> credit(sandboxId, "IBRAHIM MUSA BELLO", 22_650_000L, "1900000000000004824", "BLOCKED", "R1");
                case "reused-payment" -> reused(sandboxId);
                default -> throw ApiException.validation("scenario");
            };
            jdbc.sql("""
                    insert into scenario_runs (sandbox_id, name, finished_at)
                    values (:sandboxId, :name, :at)
                    """)
                    .param("sandboxId", sandboxId)
                    .param("name", name)
                    .param("at", SqlTime.offset(Instant.now()))
                    .update();
            sessions.focusLive(sandboxId, shot.orderId(), shot.screenVersion());
            log.info("scenario finished sandbox={} name={} screen={}", sandboxId, name, shot.screen());
            return Map.of(
                    "scenario", name,
                    "orderId", shot.orderId(),
                    "state", shot.state(),
                    "screen", shot.screen());
        } finally {
            running.remove(sandboxId, name);
        }
    }

    private Shot buyerSaysPaid(String sandboxId, Instant now) {
        sandboxes.markPaid(sandboxId, "1900000000000004821", now);
        return await(sandboxId, "1900000000000004821", "BUYER_MARKED_PAID", null);
    }

    private Shot credit(String sandboxId, String sender, long amount, String orderId, String state, String reason) {
        Map<String, Object> sent = alerts.send(sandboxId, sender, amount, "DEMO payment", null);
        if (!Integer.valueOf(200).equals(sent.get("webhookStatus"))) {
            throw new IllegalStateException("scenario credit was not accepted");
        }
        return await(sandboxId, orderId, state, reason);
    }

    private Shot reused(String sandboxId) {
        Map<String, Object> sent = alerts.send(sandboxId, null, null, null, DemoFixtures.ORDER_4790_REFERENCE);
        if (!Integer.valueOf(200).equals(sent.get("webhookStatus"))) {
            throw new IllegalStateException("scenario resend was not accepted");
        }
        return await(sandboxId, "1900000000000004825", "BLOCKED", "R3");
    }

    private Shot await(String sandboxId, String orderId, String state, String reason) {
        Instant deadline = Instant.now().plus(Duration.ofMillis(3500));
        while (Instant.now().isBefore(deadline)) {
            Optional<Row> row = jdbc.sql("""
                    select state, state_reason, screen_version from orders
                    where sandbox_id = :sandboxId and id = :id
                    """)
                    .param("sandboxId", sandboxId)
                    .param("id", orderId)
                    .query((rs, index) -> new Row(rs.getString("state"), rs.getString("state_reason"), rs.getInt("screen_version")))
                    .optional();
            if (row.isPresent() && state.equals(row.get().state()) && (reason == null || reason.equals(row.get().reason()))) {
                return new Shot(orderId, row.get().state(), row.get().screenVersion(), ScreenCopy.idFor(row.get().state(), row.get().reason(), false, false));
            }
            try {
                Thread.sleep(40);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        throw new IllegalStateException("scenario did not reach " + state);
    }

    private boolean finished(String sandboxId, String name) {
        Long count = jdbc.sql("""
                select count(*) from scenario_runs where sandbox_id = :sandboxId and name = :name
                """)
                .param("sandboxId", sandboxId)
                .param("name", name)
                .query(Long.class)
                .single();
        return count > 0;
    }

    private static void pause() {
        try {
            Thread.sleep(1000);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private record Row(String state, String reason, int screenVersion) {
    }

    private record Shot(String orderId, String state, int screenVersion, String screen) {
    }
}
