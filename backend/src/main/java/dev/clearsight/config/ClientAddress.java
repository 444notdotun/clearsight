package dev.clearsight.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;

@Component
public class ClientAddress {

    private final boolean trustProxy;

    public ClientAddress(@Value("${clearsight.trust-proxy:false}") boolean trustProxy) {
        this.trustProxy = trustProxy;
    }

    public String remoteIp(HttpServletRequest request) {
        if (trustProxy) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String[] parts = forwarded.split(",");
                return parts[parts.length - 1].trim();
            }
        }
        return request.getRemoteAddr();
    }
}
