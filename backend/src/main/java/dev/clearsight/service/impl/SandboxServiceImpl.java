package dev.clearsight.service.impl;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.clearsight.config.ClientAddress;
import dev.clearsight.crypto.Hmacs;
import dev.clearsight.data.model.DemoFixtures;
import dev.clearsight.data.repository.MockBybitRepository;
import dev.clearsight.data.repository.SandboxRepository;
import dev.clearsight.dto.response.CreateSandboxResponse;
import dev.clearsight.dto.response.SellerResponse;
import dev.clearsight.exception.RateLimitedException;
import dev.clearsight.exception.SandboxCapacityException;
import dev.clearsight.service.HistoricalCreditService;
import dev.clearsight.service.SandboxService;
import jakarta.servlet.http.HttpServletRequest;

@Service
public class SandboxServiceImpl implements SandboxService {

    static final int MAX_ACTIVE = 25;
    static final int CREATES_PER_IP_PER_HOUR = 10;
    static final Duration TTL = Duration.ofMinutes(60);

    private final SandboxRepository sandboxes;
    private final MockBybitRepository mockOrders;
    private final HistoricalCreditService historicalCredits;
    private final SandboxRateLimiter rateLimiter;
    private final ClientAddress addresses;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final String pepper;
    private final String ipSalt;

    public SandboxServiceImpl(
            SandboxRepository sandboxes,
            MockBybitRepository mockOrders,
            HistoricalCreditService historicalCredits,
            SandboxRateLimiter rateLimiter,
            ClientAddress addresses,
            Clock clock,
            @Value("${API_KEY_PEPPER}") String pepper,
            @Value("${IP_SALT}") String ipSalt) {
        this.sandboxes = sandboxes;
        this.mockOrders = mockOrders;
        this.historicalCredits = historicalCredits;
        this.rateLimiter = rateLimiter;
        this.addresses = addresses;
        this.clock = clock;
        this.pepper = pepper;
        this.ipSalt = ipSalt;
    }

    @Override
    @Transactional
    public CreateSandboxResponse create(HttpServletRequest request) {
        Instant now = clock.instant();
        sandboxes.lockCreate();
        rejectAtCapacity(sandboxes.countActive(now), now);
        String ipHash = Hmacs.sha256Hex(ipSalt, addresses.remoteIp(request));
        rejectIpRate(ipHash, now);
        String id = newId();
        String token = newToken();
        String tokenHash = Hmacs.sha256Hex(pepper, token);
        Instant expiresAt = now.plus(TTL);
        sandboxes.insertSandbox(id, tokenHash, ipHash, expiresAt, now);
        seedFixtures(id, now);
        historicalCredits.seed(id);
        return new CreateSandboxResponse(id, token, expiresAt, SellerResponse.demo());
    }

    private void rejectAtCapacity(int active, Instant now) {
        if (active >= MAX_ACTIVE) {
            throw new SandboxCapacityException(retryAfterCapacity(now));
        }
    }

    private void rejectIpRate(String ipHash, Instant now) {
        Optional<Integer> retry = rateLimiter.tryAcquire(ipHash, now, CREATES_PER_IP_PER_HOUR);
        if (retry.isPresent()) {
            throw new RateLimitedException(retry.get());
        }
    }

    private void seedFixtures(String id, Instant now) {
        for (DemoFixtures.Fixture fixture : DemoFixtures.all()) {
            Instant createdAt = fixture.createdAt() == null ? now : fixture.createdAt();
            mockOrders.insertFixture(id, fixture, createdAt);
            if (fixture.seedProjection()) {
                mockOrders.seedReleasedProjection(id, fixture);
            }
        }
    }

    private int retryAfterCapacity(Instant now) {
        return sandboxes.soonestExpiry(now)
                .map(expiry -> (int) Math.max(1, Duration.between(now, expiry).toSeconds()))
                .orElse(60);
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
}
