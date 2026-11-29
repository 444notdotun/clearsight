package dev.clearsight.service;

import dev.clearsight.dto.response.BankWebhookResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface BankWebhookService {
    int MAX_BYTES = 64 * 1024;

    BankWebhookResponse receive(HttpServletRequest request);

    boolean reverify(byte[] rawBody, String header);
}
