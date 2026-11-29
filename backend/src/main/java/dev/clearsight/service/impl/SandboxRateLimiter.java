package dev.clearsight.service.impl;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

@Component
public class SandboxRateLimiter {

    private final ConcurrentHashMap<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    public Optional<Integer> tryAcquire(String ipHash, Instant now, int limit) {
        return tryAcquire(ipHash, now, limit, Duration.ofHours(1));
    }

    public Optional<Integer> tryAcquire(String key, Instant now, int limit, Duration window) {
        Deque<Instant> deque = hits.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (deque) {
            Instant cutoff = now.minus(window);
            while (!deque.isEmpty() && !deque.peekFirst().isAfter(cutoff)) {
                deque.removeFirst();
            }
            if (deque.size() >= limit) {
                Instant oldest = deque.peekFirst();
                long seconds = Duration.between(now, oldest.plus(window)).toSeconds();
                return Optional.of((int) Math.max(seconds, 1));
            }
            deque.addLast(now);
            return Optional.empty();
        }
    }
}
