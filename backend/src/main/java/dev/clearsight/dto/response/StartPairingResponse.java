package dev.clearsight.dto.response;

public record StartPairingResponse(String pairingId, String code, int expiresInS) {
}
