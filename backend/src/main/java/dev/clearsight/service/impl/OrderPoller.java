package dev.clearsight.service.impl;

import dev.clearsight.data.repository.OrderRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import dev.clearsight.service.OrderPollingService;

import dev.clearsight.client.BybitClient;
import dev.clearsight.data.repository.SandboxRepository;

@Component
public class OrderPoller implements OrderPollingService {

    private static final Logger log = LoggerFactory.getLogger(OrderPoller.class);

    private final SandboxRepository sandboxes;
    private final BybitClient bybit;
    private final OrderRepository orders;
    private final Clock clock;

    public OrderPoller(SandboxRepository sandboxes, BybitClient bybit, OrderRepository orders, Clock clock) {
        this.sandboxes = sandboxes;
        this.bybit = bybit;
        this.orders = orders;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${clearsight.poll-delay-ms:1000}")
    public void tick() {
        for (String sandboxId : sandboxes.dueIds(clock.instant())) {
            poll(sandboxId);
        }
    }

    public void poll(String sandboxId) {
        Instant now = clock.instant();
        try {
            Set<String> seen = new HashSet<>();
            for (BybitClient.ListedOrder listed : bybit.list(sandboxId)) {
                seen.add(listed.id());
                String previousAmount = orders.rawAmount(sandboxId, listed.id()).orElse(null);
                OrderRepository.Projection current = orders.find(sandboxId, listed.id()).orElse(null);
                boolean changed = current == null
                        || current.bybitStatus() != listed.status()
                        || previousAmount == null
                        || !previousAmount.equals(listed.amount());
                if (changed) {
                    orders.project(sandboxId, bybit.info(sandboxId, listed.id()));
                    log.info("order projected sandbox={} order={} bybitStatus={}", sandboxId, listed.id(), listed.status());
                }
            }
            for (String orderId : orders.pollableIds(sandboxId)) {
                if (!seen.contains(orderId)) {
                    orders.project(sandboxId, bybit.info(sandboxId, orderId));
                    log.info("order refreshed sandbox={} order={}", sandboxId, orderId);
                }
            }
            sandboxes.schedulePoll(sandboxId, now.plusSeconds(2), 0, false);
        } catch (RuntimeException ex) {
            int failures = sandboxes.pollFailures(sandboxId) + 1;
            sandboxes.schedulePoll(sandboxId, now.plus(backoff(failures)), failures, true);
            log.warn("bybit poll failed sandbox={} failures={}", sandboxId, failures);
        }
    }

    public static Duration backoff(int failures) {
        int shift = Math.min(Math.max(failures, 1), 4);
        long seconds = Math.min(30, 2L << (shift - 1));
        return Duration.ofSeconds(seconds);
    }
}
