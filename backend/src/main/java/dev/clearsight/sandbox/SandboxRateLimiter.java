package dev.clearsight.sandbox;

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
        Deque<Instant> deque = hits.computeIfAbsent(ipHash, key -> new ArrayDeque<>());
        synchronized (deque) {
            Instant cutoff = now.minus(Duration.ofHours(1));
            while (!deque.isEmpty() && !deque.peekFirst().isAfter(cutoff)) {
                deque.removeFirst();
            }
            if (deque.size() >= limit) {
                Instant oldest = deque.peekFirst();
                long seconds = Duration.between(now, oldest.plus(Duration.ofHours(1))).toSeconds();
                return Optional.of((int) Math.max(seconds, 1));
            }
            deque.addLast(now);
            return Optional.empty();
        }
    }
}
