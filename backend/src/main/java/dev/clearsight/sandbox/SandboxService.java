package dev.clearsight.sandbox;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.clearsight.api.ApiException;
import dev.clearsight.bank.HistoricalCreditSeeder;
import dev.clearsight.bybit.MockBybitRepository;
import dev.clearsight.crypto.Hmacs;
import jakarta.servlet.http.HttpServletRequest;

@Service
public class SandboxService {

    static final int MAX_ACTIVE = 25;
    static final int CREATES_PER_IP_PER_HOUR = 10;
    static final Duration TTL = Duration.ofMinutes(60);

    private final SandboxRepository sandboxes;
    private final MockBybitRepository mockOrders;
    private final HistoricalCreditSeeder historicalCredits;
    private final SandboxRateLimiter rateLimiter;
    private final SecureRandom random = new SecureRandom();
    private final String pepper;
    private final String ipSalt;
    private final boolean trustProxy;

    public SandboxService(
            SandboxRepository sandboxes,
            MockBybitRepository mockOrders,
            HistoricalCreditSeeder historicalCredits,
            SandboxRateLimiter rateLimiter,
            @Value("${API_KEY_PEPPER}") String pepper,
            @Value("${IP_SALT}") String ipSalt,
            @Value("${clearsight.trust-proxy:false}") boolean trustProxy) {
        this.sandboxes = sandboxes;
        this.mockOrders = mockOrders;
        this.historicalCredits = historicalCredits;
        this.rateLimiter = rateLimiter;
        this.pepper = pepper;
        this.ipSalt = ipSalt;
        this.trustProxy = trustProxy;
    }

    public record Created(String sandboxId, String sandboxToken, Instant expiresAt) {
    }

    public record Seller(String displayName, String accountLast4) {
        public static Seller demo() {
            return new Seller("Demo Seller", "0902");
        }
    }

    @Transactional
    public Created create(HttpServletRequest request, Instant now) {
        sandboxes.lockCreate();
        int active = sandboxes.countActive(now);
        if (active >= MAX_ACTIVE) {
            throw ApiException.sandboxCapacity(retryAfterCapacity(now));
        }
        String ipHash = Hmacs.sha256Hex(ipSalt, clientIp(request));
        Optional<Integer> retry = rateLimiter.tryAcquire(ipHash, now, CREATES_PER_IP_PER_HOUR);
        if (retry.isPresent()) {
            throw ApiException.rateLimited(retry.get());
        }
        String id = newId();
        String token = newToken();
        String tokenHash = Hmacs.sha256Hex(pepper, token);
        Instant expiresAt = now.plus(TTL);
        sandboxes.insertSandbox(id, tokenHash, ipHash, expiresAt, now);
        for (DemoFixtures.Fixture fixture : DemoFixtures.all()) {
            Instant createdAt = fixture.createdAt() == null ? now : fixture.createdAt();
            mockOrders.insertFixture(id, fixture, createdAt);
            if (fixture.seedProjection()) {
                mockOrders.seedReleasedProjection(id, fixture);
            }
        }
        historicalCredits.seed(id);
        return new Created(id, token, expiresAt);
    }

    public SandboxRepository.SandboxRow require(HttpServletRequest request, String sandboxId, Instant now) {
        String token = bearerToken(request);
        String hash = Hmacs.sha256Hex(pepper, token);
        SandboxRepository.SandboxRow owner = sandboxes.findByTokenHash(hash)
                .orElseThrow(ApiException::unauthenticated);
        if (!owner.id().equals(sandboxId)) {
            throw ApiException.sandboxNotFound();
        }
        if (!owner.expiresAt().isAfter(now)) {
            throw ApiException.sandboxExpired();
        }
        return owner;
    }

    public String hashIp(String ip) {
        return Hmacs.sha256Hex(ipSalt, ip);
    }

    @Transactional
    public void addOrder(String sandboxId, String orderId, String buyer, String quantity, String amount, Instant now) {
        requireText(orderId, "orderId");
        requireText(buyer, "buyerRealName");
        requireText(quantity, "quantity");
        requireText(amount, "amount");
        if (mockOrders.find(sandboxId, orderId).isPresent()) {
            throw ApiException.validation("orderId");
        }
        if (mockOrders.countOrders(sandboxId) >= 50) {
            throw ApiException.limitReached("At most 50 orders in a sandbox.");
        }
        mockOrders.insertCustom(sandboxId, orderId, buyer, quantity, amount, now);
        sandboxes.nudgePoll(sandboxId, now);
    }

    @Transactional
    public void markPaid(String sandboxId, String orderId, Instant now) {
        MockBybitRepository.MockOrder order = mockOrders.find(sandboxId, orderId)
                .orElseThrow(() -> ApiException.validation("orderId"));
        if (order.status() == 10) {
            mockOrders.updateStatus(sandboxId, orderId, 20);
        }
        sandboxes.nudgePoll(sandboxId, now);
    }

    private int retryAfterCapacity(Instant now) {
        return sandboxes.soonestExpiry(now)
                .map(expiry -> (int) Math.max(1, Duration.between(now, expiry).toSeconds()))
                .orElse(60);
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

    private static String bearerToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw ApiException.unauthenticated();
        }
        String token = header.substring("Bearer ".length()).trim();
        if (!token.startsWith("sbt_")) {
            throw ApiException.unauthenticated();
        }
        try {
            byte[] raw = Base64.getUrlDecoder().decode(token.substring(4));
            if (raw.length < 32) {
                throw ApiException.unauthenticated();
            }
        } catch (IllegalArgumentException ex) {
            throw ApiException.unauthenticated();
        }
        return token;
    }

    private String newId() {
        String alphabet = "abcdefghijkmnpqrstuvwxyz23456789";
        byte[] bytes = new byte[12];
        random.nextBytes(bytes);
        StringBuilder id = new StringBuilder("sbx_");
        for (byte value : bytes) {
            id.append(alphabet.charAt((value & 0xff) % alphabet.length()));
        }
        return id.toString();
    }

    private String newToken() {
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        return "sbt_" + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw ApiException.validation(field);
        }
    }
}
