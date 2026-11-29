package dev.clearsight.crypto;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import dev.clearsight.crypto.Hmacs;

public final class WebhookSignatures {

    private WebhookSignatures() {
    }

    public record Parsed(long timestamp, String keyId, String hex) {
    }

    public static String sign(String secret, String keyId, long timestamp, byte[] rawBody) {
        byte[] message = (timestamp + ".").getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[message.length + rawBody.length];
        System.arraycopy(message, 0, payload, 0, message.length);
        System.arraycopy(rawBody, 0, payload, message.length, rawBody.length);
        return "t=" + timestamp + ",v1=" + keyId + ":" + Hmacs.sha512Hex(secret, payload);
    }

    public static boolean verify(String secret, String keyId, String header, byte[] rawBody, Instant now, boolean checkWindow) {
        Parsed parsed = parse(header);
        if (parsed == null || !keyId.equals(parsed.keyId()) || !parsed.hex().matches("[0-9a-f]{128}")) {
            return false;
        }
        if (checkWindow && Math.abs(now.getEpochSecond() - parsed.timestamp()) > 300) {
            return false;
        }
        String expected = sign(secret, keyId, parsed.timestamp(), rawBody);
        String actualHex = parsed.hex();
        String expectedHex = expected.substring(expected.lastIndexOf(':') + 1);
        return Hmacs.constantTimeHexEquals(expectedHex, actualHex);
    }

    static Parsed parse(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }
        Long timestamp = null;
        String version = null;
        for (String part : header.split(",")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length != 2) {
                return null;
            }
            if ("t".equals(pair[0])) {
                try {
                    timestamp = Long.parseLong(pair[1]);
                } catch (NumberFormatException ex) {
                    return null;
                }
            } else if ("v1".equals(pair[0])) {
                version = pair[1];
            }
        }
        if (timestamp == null || version == null || !version.contains(":")) {
            return null;
        }
        int split = version.indexOf(':');
        return new Parsed(timestamp, version.substring(0, split), version.substring(split + 1).toLowerCase());
    }
}
