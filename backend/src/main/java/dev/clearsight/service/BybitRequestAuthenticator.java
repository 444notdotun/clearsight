package dev.clearsight.service;

import java.util.Optional;

public interface BybitRequestAuthenticator {
    Optional<String> authenticate(String apiKey, String timestamp, String recvWindow, String signature, String rawBody);
}
