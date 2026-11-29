package dev.clearsight.client;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.stereotype.Component;

@Component
public class BankWebhookClient {

    private final WebServerApplicationContext server;
    private final String configuredBaseUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    public BankWebhookClient(
            WebServerApplicationContext server,
            @Value("${SELF_BASE_URL:}") String configuredBaseUrl) {
        this.server = server;
        this.configuredBaseUrl = configuredBaseUrl;
    }

    public int post(byte[] body, String header) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl() + "/webhooks/bank"))
                    .timeout(Duration.ofSeconds(2))
                    .header("Content-Type", "application/json")
                    .header("Paystack-Signature", header)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();
            return http.send(request, HttpResponse.BodyHandlers.ofByteArray()).statusCode();
        } catch (IOException ex) {
            throw new IllegalStateException("bank webhook call failed");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("bank webhook call failed");
        }
    }

    private String baseUrl() {
        if (configuredBaseUrl != null && !configuredBaseUrl.isBlank()) {
            return configuredBaseUrl.endsWith("/")
                    ? configuredBaseUrl.substring(0, configuredBaseUrl.length() - 1)
                    : configuredBaseUrl;
        }
        return "http://127.0.0.1:" + server.getWebServer().getPort();
    }
}
