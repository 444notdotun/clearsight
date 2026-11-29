package dev.clearsight.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import dev.clearsight.crypto.Hmacs;

@Component
public class BybitSigner {

    private final String masterSecret;

    public BybitSigner(@Value("${BYBIT_MOCK_MASTER_SECRET}") String masterSecret) {
        this.masterSecret = masterSecret;
    }

    public String deriveSecret(String apiKey) {
        return Hmacs.sha256Hex(masterSecret, apiKey);
    }

    public String sign(String secret, String timestamp, String apiKey, String recvWindow, String rawBody) {
        return Hmacs.sha256Hex(secret, timestamp + apiKey + recvWindow + rawBody);
    }
}
