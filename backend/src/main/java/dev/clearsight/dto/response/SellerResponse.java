package dev.clearsight.dto.response;

public record SellerResponse(String displayName, String accountLast4) {
    public static SellerResponse demo() {
        return new SellerResponse("Demo Seller", "0902");
    }
}
