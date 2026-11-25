package dev.clearsight.bybit;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class BybitClient {

    private final BybitSigner signer;
    private final ObjectMapper json;
    private final WebServerApplicationContext server;
    private final String configuredBaseUrl;
    private final HttpClient http;

    public BybitClient(
            BybitSigner signer,
            ObjectMapper json,
            WebServerApplicationContext server,
            @Value("${BYBIT_BASE_URL:}") String configuredBaseUrl) {
        this.signer = signer;
        this.json = json;
        this.server = server;
        this.configuredBaseUrl = configuredBaseUrl;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    }

    public List<ListedOrder> list(String sandboxId) {
        JsonNode result = post(sandboxId, "/v5/p2p/order/pending/simplifyList", "{\"page\":1,\"size\":50}");
        List<ListedOrder> orders = new ArrayList<>();
        for (JsonNode item : result.path("items")) {
            orders.add(new ListedOrder(item.path("id").asText(), item.path("status").asInt(), item.path("amount").asText()));
        }
        return orders;
    }

    public MockBybitRepository.MockOrder info(String sandboxId, String orderId) {
        String body = "{\"orderId\":\"" + orderId + "\"}";
        JsonNode result = post(sandboxId, "/v5/p2p/order/info", body);
        return new MockBybitRepository.MockOrder(
                result.path("id").asText(),
                result.path("side").asInt(),
                result.path("tokenId").asText(),
                result.path("currencyId").asText(),
                result.path("price").asText(),
                result.path("quantity").asText(),
                result.path("amount").asText(),
                result.path("status").asInt(),
                result.path("buyerRealName").asText(),
                result.path("sellerRealName").asText(),
                Instant.ofEpochMilli(Long.parseLong(result.path("createDate").asText())));
    }

    private JsonNode post(String sandboxId, String path, String body) {
        String apiKey = "mk_" + sandboxId;
        String secret = signer.deriveSecret(apiKey);
        String timestamp = Long.toString(System.currentTimeMillis());
        String recvWindow = "5000";
        String signature = signer.sign(secret, timestamp, apiKey, recvWindow, body);
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl() + path))
                .timeout(Duration.ofSeconds(2))
                .header("Content-Type", "application/json")
                .header("X-BAPI-API-KEY", apiKey)
                .header("X-BAPI-TIMESTAMP", timestamp)
                .header("X-BAPI-RECV-WINDOW", recvWindow)
                .header("X-BAPI-SIGN", signature)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        String response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString()).body();
        } catch (Exception ex) {
            throw new IllegalStateException("bybit call failed");
        }
        try {
            JsonNode root = json.readTree(response);
            if (root.path("ret_code").asInt(-1) != 0) {
                throw new IllegalStateException("bybit ret_code " + root.path("ret_code").asInt());
            }
            return root.path("result");
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("bybit response unreadable");
        }
    }

    private String baseUrl() {
        if (configuredBaseUrl != null && !configuredBaseUrl.isBlank()) {
            return configuredBaseUrl.endsWith("/")
                    ? configuredBaseUrl.substring(0, configuredBaseUrl.length() - 1)
                    : configuredBaseUrl;
        }
        return "http://127.0.0.1:" + server.getWebServer().getPort() + "/bybit-mock";
    }

    public record ListedOrder(String id, int status, String amount) {
    }
}
