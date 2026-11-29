package dev.clearsight.service.impl;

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

import java.time.Clock;

import dev.clearsight.dto.response.ScenarioRunResponse;
import dev.clearsight.dto.response.SendBankCreditResponse;
import dev.clearsight.service.BankAlertService;
import dev.clearsight.service.SandboxAccessService;
import dev.clearsight.service.SandboxOrderService;
import dev.clearsight.service.ScenarioService;
import jakarta.servlet.http.HttpServletRequest;
import dev.clearsight.data.SqlTime;
import dev.clearsight.data.repository.DeviceSessions;
import dev.clearsight.data.model.DemoFixtures;
import dev.clearsight.mapping.ScreenCopy;
import dev.clearsight.exception.ScenarioAlreadyRunException;
import dev.clearsight.exception.ScenarioBusyException;
import dev.clearsight.exception.ScenarioOutOfOrderException;
import dev.clearsight.exception.ValidationFailedException;

@Service
public class ScenarioServiceImpl implements ScenarioService {

    private static final Logger log = LoggerFactory.getLogger(ScenarioServiceImpl.class);
    static final List<String> ORDER = List.of(
            "buyer-says-paid",
            "name-mismatch",
            "legit-payment",
            "close-match",
            "short-payment",
            "reused-payment");

    private final JdbcClient jdbc;
    private final SandboxAccessService access;
    private final SandboxOrderService orders;
    private final BankAlertService alerts;
    private final DeviceSessions sessions;
    private final Clock clock;
    private final ConcurrentHashMap<String, String> running = new ConcurrentHashMap<>();

    public ScenarioServiceImpl(
            JdbcClient jdbc,
            SandboxAccessService access,
            SandboxOrderService orders,
            BankAlertService alerts,
            DeviceSessions sessions,
            Clock clock) {
        this.jdbc = jdbc;
        this.access = access;
        this.orders = orders;
        this.alerts = alerts;
        this.sessions = sessions;
        this.clock = clock;
    }

    @Override
    public ScenarioRunResponse run(HttpServletRequest request, String sandboxId, String name) {
        access.require(request, sandboxId);
        return run(sandboxId, name, clock.instant());
    }

    public ScenarioRunResponse run(String sandboxId, String name, Instant now) {
        int index = ORDER.indexOf(name);
        if (index < 0) {
            throw new ValidationFailedException("scenario");
        }
        if (finished(sandboxId, name)) {
            throw new ScenarioAlreadyRunException();
        }
        if (running.putIfAbsent(sandboxId, name) != null) {
            throw new ScenarioBusyException();
        }
        try {
            for (int earlier = 0; earlier < index; earlier++) {
                if (!finished(sandboxId, ORDER.get(earlier))) {
                    throw new ScenarioOutOfOrderException();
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
                default -> throw new ValidationFailedException("scenario");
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
            return new ScenarioRunResponse(name, shot.orderId(), shot.state(), shot.screen());
        } finally {
            running.remove(sandboxId, name);
        }
    }

    private Shot buyerSaysPaid(String sandboxId, Instant now) {
        orders.markPaid(sandboxId, "1900000000000004821", now);
        return await(sandboxId, "1900000000000004821", "BUYER_MARKED_PAID", null);
    }

    private Shot credit(String sandboxId, String sender, long amount, String orderId, String state, String reason) {
        SendBankCreditResponse sent = alerts.send(sandboxId, sender, amount, "DEMO payment", null);
        if (sent.webhookStatus() != 200) {
            throw new IllegalStateException("scenario credit was not accepted");
        }
        return await(sandboxId, orderId, state, reason);
    }

    private Shot reused(String sandboxId) {
        SendBankCreditResponse sent = alerts.send(sandboxId, null, null, null, DemoFixtures.ORDER_4790_REFERENCE);
        if (sent.webhookStatus() != 200) {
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
