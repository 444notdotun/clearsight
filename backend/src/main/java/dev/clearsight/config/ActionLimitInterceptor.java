package dev.clearsight.config;

import java.time.Clock;
import java.time.Duration;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import dev.clearsight.service.impl.SandboxRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import dev.clearsight.exception.RateLimitedException;

@Component
public class ActionLimitInterceptor implements HandlerInterceptor {

    static final int ACTIONS_PER_MINUTE = 30;

    private final SandboxRateLimiter limiter;
    private final Clock clock;

    public ActionLimitInterceptor(SandboxRateLimiter limiter, Clock clock) {
        this.limiter = limiter;
        this.clock = clock;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String sandboxId = sandboxId(request.getRequestURI());
        if (sandboxId == null) {
            return true;
        }
        limiter.tryAcquire("actions:" + sandboxId, clock.instant(), ACTIONS_PER_MINUTE, Duration.ofMinutes(1))
                .ifPresent(retry -> {
                    throw new RateLimitedException(retry);
                });
        return true;
    }

    static String sandboxId(String uri) {
        String prefix = "/api/v1/sandboxes/";
        if (uri == null || !uri.startsWith(prefix)) {
            return null;
        }
        String rest = uri.substring(prefix.length());
        int slash = rest.indexOf('/');
        if (slash <= 0) {
            return null;
        }
        return rest.substring(0, slash);
    }
}
