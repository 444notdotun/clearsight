package dev.clearsight.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.Base64;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import dev.clearsight.crypto.Hmacs;
import dev.clearsight.data.repository.SandboxRepository;
import dev.clearsight.exception.SandboxExpiredException;
import dev.clearsight.exception.SandboxNotFoundException;
import dev.clearsight.exception.UnauthenticatedException;
import dev.clearsight.service.SandboxAccessService;
import jakarta.servlet.http.HttpServletRequest;

@Service
public class SandboxAccessServiceImpl implements SandboxAccessService {

    private final SandboxRepository sandboxes;
    private final Clock clock;
    private final String pepper;
    private final String ipSalt;
    private final TransactionTemplate expiredTx;

    public SandboxAccessServiceImpl(
            SandboxRepository sandboxes,
            Clock clock,
            PlatformTransactionManager transactions,
            @Value("${API_KEY_PEPPER}") String pepper,
            @Value("${IP_SALT}") String ipSalt) {
        this.sandboxes = sandboxes;
        this.clock = clock;
        this.pepper = pepper;
        this.ipSalt = ipSalt;
        this.expiredTx = new TransactionTemplate(transactions);
        this.expiredTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public SandboxRepository.SandboxRow require(HttpServletRequest request, String sandboxId) {
        return require(request, sandboxId, clock.instant());
    }

    @Override
    public SandboxRepository.SandboxRow require(HttpServletRequest request, String sandboxId, Instant now) {
        String token = bearerToken(request);
        String hash = Hmacs.sha256Hex(pepper, token);
        SandboxRepository.SandboxRow owner = sandboxes.findByTokenHash(hash)
                .orElseThrow(UnauthenticatedException::new);
        rejectWrongSandbox(owner, sandboxId);
        rejectExpired(owner, now);
        return owner;
    }

    @Override
    public String hashIp(String ip) {
        return Hmacs.sha256Hex(ipSalt, ip);
    }

    private void rejectWrongSandbox(SandboxRepository.SandboxRow owner, String sandboxId) {
        if (!owner.id().equals(sandboxId)) {
            throw new SandboxNotFoundException();
        }
    }

    private void rejectExpired(SandboxRepository.SandboxRow owner, Instant now) {
        if (owner.expiresAt().isAfter(now)) {
            return;
        }
        expiredTx.executeWithoutResult(status -> sandboxes.markExpired(owner.id(), now));
        throw new SandboxExpiredException();
    }

    private static String bearerToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new UnauthenticatedException();
        }
        String token = header.substring("Bearer ".length()).trim();
        rejectMalformedToken(token);
        return token;
    }

    private static void rejectMalformedToken(String token) {
        if (!token.startsWith("sbt_")) {
            throw new UnauthenticatedException();
        }
        try {
            byte[] raw = Base64.getUrlDecoder().decode(token.substring(4));
            if (raw.length < 32) {
                throw new UnauthenticatedException();
            }
        } catch (IllegalArgumentException ex) {
            throw new UnauthenticatedException();
        }
    }
}
