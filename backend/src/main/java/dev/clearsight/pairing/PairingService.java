package dev.clearsight.pairing;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import dev.clearsight.api.ApiException;
import dev.clearsight.crypto.Hmacs;
import dev.clearsight.jdbc.SqlTime;
import dev.clearsight.sandbox.SandboxService;
import jakarta.servlet.http.HttpServletRequest;

@Service
public class PairingService {

    static final Duration CODE_TTL = Duration.ofSeconds(300);
    static final int STARTS_PER_MINUTE = 10;
    static final int PENDING_CAP = 200;
    static final int WRONG_CODES_BEFORE_LOCK = 5;

    private final JdbcClient jdbc;
    private final DeviceSessions sessions;
    private final SandboxService sandboxes;
    private final SecureRandom random = new SecureRandom();
    private final String pepper;
    private final String ipSalt;
    private final boolean trustProxy;
    private final TransactionTemplate failureTx;

    public PairingService(
            JdbcClient jdbc,
            DeviceSessions sessions,
            SandboxService sandboxes,
            PlatformTransactionManager transactions,
            @Value("${API_KEY_PEPPER}") String pepper,
            @Value("${IP_SALT}") String ipSalt,
            @Value("${clearsight.trust-proxy:false}") boolean trustProxy) {
        this.jdbc = jdbc;
        this.sessions = sessions;
        this.sandboxes = sandboxes;
        this.pepper = pepper;
        this.ipSalt = ipSalt;
        this.trustProxy = trustProxy;
        this.failureTx = new TransactionTemplate(transactions);
        this.failureTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional
    public Map<String, Object> start(HttpServletRequest request, Instant now) {
        String ipHash = Hmacs.sha256Hex(ipSalt, clientIp(request));
        jdbc.sql("delete from pair_starts where at < :cutoff").param("cutoff", SqlTime.offset(now.minus(Duration.ofHours(1)))).update();
        Long recent = jdbc.sql("""
                select count(*) from pair_starts where ip_hash = :ip and at > :since
                """)
                .param("ip", ipHash)
                .param("since", SqlTime.offset(now.minus(Duration.ofMinutes(1))))
                .query(Long.class)
                .single();
        if (recent >= STARTS_PER_MINUTE) {
            throw ApiException.rateLimited(60);
        }
        Long pending = jdbc.sql("""
                select count(*) from pairings where status = 'PENDING' and expires_at > :now
                """)
                .param("now", SqlTime.offset(now))
                .query(Long.class)
                .single();
        if (pending >= PENDING_CAP) {
            throw ApiException.pairingCapacity();
        }
        jdbc.sql("insert into pair_starts (ip_hash, at) values (:ip, :at)")
                .param("ip", ipHash)
                .param("at", SqlTime.offset(now))
                .update();
        String code = String.format("%06d", random.nextInt(1_000_000));
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                insert into pairings (id, code_hash, status, expires_at)
                values (:id, :hash, 'PENDING', :expires)
                """)
                .param("id", id)
                .param("hash", Hmacs.sha256Hex(pepper, code))
                .param("expires", SqlTime.offset(now.plus(CODE_TTL)))
                .update();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("pairingId", id.toString());
        body.put("code", code);
        body.put("expiresInS", 300);
        return body;
    }

    @Transactional
    public void confirm(HttpServletRequest request, String sandboxId, String rawCode, Instant now) {
        sandboxes.require(request, sandboxId, now);
        String code = rawCode == null ? "" : rawCode.replace(" ", "");
        Long failures = jdbc.sql("""
                select count(*) from pairing_failures
                where sandbox_id = :sandboxId and at > :since
                """)
                .param("sandboxId", sandboxId)
                .param("since", SqlTime.offset(now.minus(Duration.ofMinutes(10))))
                .query(Long.class)
                .single();
        if (failures >= WRONG_CODES_BEFORE_LOCK) {
            throw ApiException.pairingLocked(600);
        }
        Optional<Pending> pending = jdbc.sql("""
                select id, expires_at from pairings
                where code_hash = :hash and status = 'PENDING'
                order by created_at
                limit 1
                """)
                .param("hash", Hmacs.sha256Hex(pepper, code))
                .query((rs, row) -> new Pending(rs.getObject("id", UUID.class), rs.getTimestamp("expires_at").toInstant()))
                .optional();
        if (pending.isEmpty()) {
            failureTx.executeWithoutResult(status -> jdbc.sql("insert into pairing_failures (sandbox_id, at) values (:sandboxId, :at)")
                    .param("sandboxId", sandboxId)
                    .param("at", SqlTime.offset(now))
                    .update());
            throw ApiException.pairingNotFound();
        }
        Pending match = pending.get();
        if (!match.expiresAt().isAfter(now)) {
            jdbc.sql("update pairings set status = 'EXPIRED' where id = :id").param("id", match.id()).update();
            throw ApiException.pairingExpired();
        }
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String token = "st_" + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        String hash = Hmacs.sha256Hex(pepper, token);
        sessions.revokeLive(sandboxId, now);
        DeviceSessions.Focus focus = sessions.firstOpen(sandboxId).orElse(null);
        sessions.insert(hash, sandboxId, focus == null ? null : focus.orderId(), focus == null ? null : focus.screenVersion(), now);
        jdbc.sql("""
                update pairings
                set status = 'PAIRED', sandbox_id = :sandboxId, token_plain = :token
                where id = :id
                """)
                .param("sandboxId", sandboxId)
                .param("token", token)
                .param("id", match.id())
                .update();
    }

    @Transactional
    public Map<String, Object> poll(String pairingId, Instant now) {
        UUID id;
        try {
            id = UUID.fromString(pairingId);
        } catch (IllegalArgumentException ex) {
            throw ApiException.pairingNotFound();
        }
        Optional<Row> row = jdbc.sql("""
                select status, expires_at, token_plain from pairings where id = :id for update
                """)
                .param("id", id)
                .query((rs, index) -> new Row(
                        rs.getString("status"),
                        rs.getTimestamp("expires_at").toInstant(),
                        rs.getString("token_plain")))
                .optional();
        if (row.isEmpty()) {
            throw ApiException.pairingNotFound();
        }
        Row pairing = row.get();
        Map<String, Object> body = new LinkedHashMap<>();
        if ("PENDING".equals(pairing.status()) && !pairing.expiresAt().isAfter(now)) {
            jdbc.sql("update pairings set status = 'EXPIRED' where id = :id").param("id", id).update();
            body.put("status", "EXPIRED");
            return body;
        }
        if ("PAIRED".equals(pairing.status()) && pairing.token() != null) {
            jdbc.sql("update pairings set status = 'CONSUMED', token_plain = null where id = :id").param("id", id).update();
            body.put("status", "PAIRED");
            body.put("sessionToken", pairing.token());
            return body;
        }
        if ("PENDING".equals(pairing.status())) {
            body.put("status", "PENDING");
            return body;
        }
        body.put("status", "CONSUMED");
        return body;
    }

    public DeviceSessions.Session requireSession(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw ApiException.unauthenticated();
        }
        String token = header.substring("Bearer ".length()).trim();
        if (!token.startsWith("st_")) {
            throw ApiException.unauthenticated();
        }
        DeviceSessions.Session session = sessions.find(Hmacs.sha256Hex(pepper, token))
                .orElseThrow(ApiException::unauthenticated);
        if (session.revoked()) {
            throw ApiException.sessionRevoked();
        }
        return session;
    }

    private String clientIp(HttpServletRequest request) {
        if (trustProxy) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String[] parts = forwarded.split(",");
                return parts[parts.length - 1].trim();
            }
        }
        return request.getRemoteAddr();
    }

    private record Pending(UUID id, Instant expiresAt) {
    }

    private record Row(String status, Instant expiresAt, String token) {
    }
}
