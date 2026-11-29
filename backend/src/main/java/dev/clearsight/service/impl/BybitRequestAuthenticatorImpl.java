package dev.clearsight.service.impl;

import java.time.Clock;
import java.util.Optional;

import org.springframework.stereotype.Service;

import dev.clearsight.client.BybitSigner;
import dev.clearsight.crypto.Hmacs;
import dev.clearsight.data.repository.SandboxRepository;
import dev.clearsight.service.BybitRequestAuthenticator;

@Service
public class BybitRequestAuthenticatorImpl implements BybitRequestAuthenticator {

    private final BybitSigner signer;
    private final SandboxRepository sandboxes;
    private final Clock clock;

    public BybitRequestAuthenticatorImpl(BybitSigner signer, SandboxRepository sandboxes, Clock clock) {
        this.signer = signer;
        this.sandboxes = sandboxes;
        this.clock = clock;
    }

    @Override
    public Optional<String> authenticate(String apiKey, String timestamp, String recvWindow, String signature, String rawBody) {
        String window = recvWindow == null || recvWindow.isBlank() ? "5000" : recvWindow;
        if (!withinWindow(timestamp, window) || apiKey == null || !apiKey.startsWith("mk_")) {
            return Optional.empty();
        }
        String sandboxId = apiKey.substring(3);
        if (sandboxes.findById(sandboxId).isEmpty()) {
            return Optional.empty();
        }
        String expected = signer.sign(signer.deriveSecret(apiKey), timestamp, apiKey, window, rawBody);
        if (signature == null || !Hmacs.constantTimeHexEquals(expected, signature.toLowerCase())) {
            return Optional.empty();
        }
        return Optional.of(sandboxId);
    }

    private boolean withinWindow(String timestamp, String recvWindow) {
        try {
            long ts = Long.parseLong(timestamp);
            long window = Long.parseLong(recvWindow);
            if (window <= 0 || window > 60_000) {
                return false;
            }
            return Math.abs(clock.millis() - ts) <= window;
        } catch (RuntimeException ex) {
            return false;
        }
    }
}
