package dev.clearsight.config;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;

import dev.clearsight.service.BybitRequestAuthenticator;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class BybitSignatureFilter extends OncePerRequestFilter {

    public static final String SANDBOX_ATTR = "clearsight.bybitSandboxId";

    private final BybitRequestAuthenticator authenticator;
    private final ObjectMapper json;
    private final java.time.Clock clock;

    public BybitSignatureFilter(BybitRequestAuthenticator authenticator, ObjectMapper json, java.time.Clock clock) {
        this.authenticator = authenticator;
        this.json = json;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/bybit-mock/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        byte[] body = request.getInputStream().readAllBytes();
        String raw = new String(body, java.nio.charset.StandardCharsets.UTF_8);
        Optional<String> sandboxId = authenticator.authenticate(
                request.getHeader("X-BAPI-API-KEY"),
                request.getHeader("X-BAPI-TIMESTAMP"),
                request.getHeader("X-BAPI-RECV-WINDOW"),
                request.getHeader("X-BAPI-SIGN"),
                raw);
        if (sandboxId.isEmpty()) {
            writeReject(response);
            return;
        }
        request.setAttribute(SANDBOX_ATTR, sandboxId.get());
        chain.doFilter(new CachedBodyRequest(request, body), response);
    }

    private void writeReject(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/json");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ret_code", 10004);
        body.put("ret_msg", "error sign");
        body.put("result", null);
        body.put("ext_code", "");
        body.put("ext_info", Map.of());
        body.put("time_now", timeNow());
        response.getWriter().write(json.writeValueAsString(body));
    }

    private String timeNow() {
        return String.format(java.util.Locale.US, "%.3f", clock.millis() / 1000.0);
    }

    static final class CachedBodyRequest extends HttpServletRequestWrapper {
        private final byte[] body;

        CachedBodyRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public jakarta.servlet.ServletInputStream getInputStream() {
            return new jakarta.servlet.ServletInputStream() {
                private int index;

                @Override
                public int read() {
                    if (index >= body.length) {
                        return -1;
                    }
                    return body[index++] & 0xff;
                }

                @Override
                public boolean isFinished() {
                    return index >= body.length;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(jakarta.servlet.ReadListener readListener) {
                }
            };
        }
    }
}
