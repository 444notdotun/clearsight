package dev.clearsight.data.model;

import java.time.Instant;
import java.util.List;

/**
 * Fictional DEMO orders. Nothing here is a real person, a real payment, or a Bybit account.
 * Open amounts are unique. 4790 is already completed and shares 124,000 with the later open order 4825.
 */
public final class DemoFixtures {

    public static final String SELLER = "DEMO SELLER";
    public static final Instant ORDER_4790_CREATED = Instant.parse("2026-11-24T09:15:00Z");
    public static final Instant ORDER_4790_PAID_AT = Instant.parse("2026-11-24T09:20:00Z");
    public static final String ORDER_4790_REFERENCE = "SIM_4790_SEED01";
    public static final String ORDER_4790_SESSION = "100004261124092000000000000790";
    public static final String ORDER_4790 = "1900000000000004790";

    private DemoFixtures() {
    }

    public record Fixture(
            String orderId,
            String buyer,
            String quantity,
            String amount,
            int status,
            Instant createdAt,
            boolean seedProjection) {
    }

    public static List<Fixture> all() {
        return List.of(
                open("1900000000000004821", "ADEBAYO OLUWASEUN KEHINDE", "120", "186000.00", 10),
                open("1900000000000004822", "NGOZI ADAEZE EZE", "100", "155000.00", 10),
                open("1900000000000004823", "ADEBAYO OLUWASEUN KEHINDE", "50", "77500.00", 10),
                open("1900000000000004824", "IBRAHIM MUSA BELLO", "150", "232500.00", 20),
                open("1900000000000004825", "FOLASADE TEMITOPE ADEYEMI", "80", "124000.00", 10),
                new Fixture(
                        "1900000000000004790",
                        "FOLASADE TEMITOPE ADEYEMI",
                        "80",
                        "124000.00",
                        50,
                        ORDER_4790_CREATED,
                        true));
    }

    private static Fixture open(String orderId, String buyer, String quantity, String amount, int status) {
        return new Fixture(orderId, buyer, quantity, amount, status, null, false);
    }
}
