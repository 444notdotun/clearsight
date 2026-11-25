package dev.clearsight.order;

public final class PollTransition {

    public static final String AWAITING_PAYMENT = "AWAITING_PAYMENT";
    public static final String BUYER_MARKED_PAID = "BUYER_MARKED_PAID";
    public static final String REVIEW = "REVIEW";
    public static final String CLOSED = "CLOSED";
    public static final String RELEASED = "RELEASED";
    public static final String AMOUNT_UNPARSEABLE = "AMOUNT_UNPARSEABLE";

    private PollTransition() {
    }

    public record Decision(String state, String reason, boolean changed) {
    }

    public static Decision project(String currentState, boolean amountOk, int bybitStatus) {
        if (!amountOk) {
            Decision next = new Decision(REVIEW, AMOUNT_UNPARSEABLE, true);
            if (REVIEW.equals(currentState)) {
                return new Decision(REVIEW, AMOUNT_UNPARSEABLE, false);
            }
            return next;
        }
        if (RELEASED.equals(currentState)) {
            return new Decision(RELEASED, null, false);
        }
        String state = switch (bybitStatus) {
            case 20 -> BUYER_MARKED_PAID;
            case 30, 40 -> CLOSED;
            default -> AWAITING_PAYMENT;
        };
        boolean changed = currentState == null || !currentState.equals(state);
        return new Decision(state, null, changed);
    }
}
