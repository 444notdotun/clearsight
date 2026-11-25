package dev.clearsight.crypto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class Hmacs {

    private Hmacs() {
    }

    public static String sha256Hex(String secret, String message) {
        return macHex("HmacSHA256", secret, message.getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256Hex(String secret, byte[] message) {
        return macHex("HmacSHA256", secret, message);
    }

    public static String sha512Hex(String secret, byte[] message) {
        return macHex("HmacSHA512", secret, message);
    }

    private static String macHex(String algorithm, String secret, byte[] message) {
        try {
            Mac mac = Mac.getInstance(algorithm);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), algorithm));
            return HexFormat.of().formatHex(mac.doFinal(message));
        } catch (Exception ex) {
            throw new IllegalStateException("HMAC is not available");
        }
    }

    public static boolean constantTimeHexEquals(String expectedHex, String actualHex) {
        if (expectedHex == null || actualHex == null || expectedHex.length() != actualHex.length()) {
            return false;
        }
        return MessageDigest.isEqual(
                expectedHex.getBytes(StandardCharsets.US_ASCII),
                actualHex.getBytes(StandardCharsets.US_ASCII));
    }
}
