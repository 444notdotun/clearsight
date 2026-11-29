package dev.clearsight.service.impl;

import dev.clearsight.data.repository.SandboxRepository;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import dev.clearsight.service.SandboxExpiry;

@Component
public class ExpiredSandboxCleaner implements SandboxExpiry {

    private static final Logger log = LoggerFactory.getLogger(ExpiredSandboxCleaner.class);

    private final SandboxRepository sandboxes;
    private final Clock clock;

    public ExpiredSandboxCleaner(SandboxRepository sandboxes, Clock clock) {
        this.sandboxes = sandboxes;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public int deleteExpired() {
        int deleted = sandboxes.deleteExpired(clock.instant());
        if (deleted > 0) {
            log.info("expired sandboxes deleted count={}", deleted);
        }
        return deleted;
    }
}
