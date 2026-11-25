package dev.clearsight.bybit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;

import dev.clearsight.crypto.Hmacs;
import dev.clearsight.sandbox.SandboxRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class BybitSignatureFilter extends OncePerRequestFilter {

    static final String SANDBOX_ATTR = "clearsight.bybitSandboxId";

    private final BybitSigner signer;
    private final SandboxRepository sandboxes;
    private final ObjectMapper json;
    private final Clock clock;

    public BybitSignatureFilter(
            BybitSigner signer,
            SandboxRepository sandboxes,
            ObjectMapper json,
            Clock clock) {
        this.signer = signer;
        this.sandboxes = sandboxes;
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
        String raw = new String(body, StandardCharsets.UTF_8);
        String apiKey = request.getHeader("X-BAPI-API-KEY");
        String timestamp = request.getHeader("X-BAPI-TIMESTAMP");
        String recvWindow = request.getHeader("X-BAPI-RECV-WINDOW");
        String signature = request.getHeader("X-BAPI-SIGN");
        if (recvWindow == null || recvWindow.isBlank()) {
            recvWindow = "5000";
        }
        if (!validWindow(timestamp, recvWindow) || apiKey == null || !apiKey.startsWith("mk_")) {
            writeReject(response);
            return;
        }
        String sandboxId = apiKey.substring(3);
        if (sandboxes.findById(sandboxId).isEmpty()) {
            writeReject(response);
            return;
        }
        String expected = signer.sign(signer.deriveSecret(apiKey), timestamp, apiKey, recvWindow, raw);
        if (signature == null || !Hmacs.constantTimeHexEquals(expected, signature.toLowerCase())) {
            writeReject(response);
            return;
        }
        request.setAttribute(SANDBOX_ATTR, sandboxId);
        chain.doFilter(new CachedBodyRequest(request, body), response);
    }

    private boolean validWindow(String timestamp, String recvWindow) {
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
