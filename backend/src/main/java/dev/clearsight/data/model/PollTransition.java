package dev.clearsight.data.model;

public final class PollTransition {

    public static final String AWAITING_PAYMENT = "AWAITING_PAYMENT";
    public static final String BUYER_MARKED_PAID = "BUYER_MARKED_PAID";
    public static final String CHECKING = "CHECKING";
    public static final String REVIEW = "REVIEW";
    public static final String BLOCKED = "BLOCKED";
    public static final String SAFE = "SAFE";
    public static final String CLOSED = "CLOSED";
    public static final String RELEASED = "RELEASED";
    public static final String RELEASED_EXTERNALLY = "RELEASED_EXTERNALLY";
    public static final String RELEASING = "RELEASING";
    public static final String RELEASE_FAILED = "RELEASE_FAILED";
    public static final String AMOUNT_UNPARSEABLE = "AMOUNT_UNPARSEABLE";

    private PollTransition() {
    }

    public record Decision(String state, String reason, boolean changed) {
    }

    public static Decision project(String currentState, boolean amountOk, int bybitStatus) {
        if (RELEASED.equals(currentState) || RELEASED_EXTERNALLY.equals(currentState) || CLOSED.equals(currentState)) {
            return new Decision(currentState, null, false);
        }
        if (RELEASING.equals(currentState) || RELEASE_FAILED.equals(currentState)) {
            return new Decision(currentState, null, false);
        }
        if (!amountOk && (currentState == null || AWAITING_PAYMENT.equals(currentState) || BUYER_MARKED_PAID.equals(currentState))) {
            return new Decision(REVIEW, AMOUNT_UNPARSEABLE, true);
        }
        if (!amountOk && REVIEW.equals(currentState)) {
            return new Decision(REVIEW, AMOUNT_UNPARSEABLE, false);
        }
        if (bybitStatus == 50 && !RELEASING.equals(currentState)) {
            return new Decision(RELEASED_EXTERNALLY, null, !RELEASED_EXTERNALLY.equals(currentState));
        }
        if (bybitStatus == 40 || bybitStatus == 30) {
            return new Decision(CLOSED, null, !CLOSED.equals(currentState));
        }
        if (BLOCKED.equals(currentState) || SAFE.equals(currentState) || CHECKING.equals(currentState) || REVIEW.equals(currentState)) {
            return new Decision(currentState, null, false);
        }
        String state = bybitStatus == 20 ? BUYER_MARKED_PAID : AWAITING_PAYMENT;
        boolean changed = currentState == null || !currentState.equals(state);
        return new Decision(state, null, changed);
    }

    public static boolean inRotation(String state) {
        return !CLOSED.equals(state) && !RELEASED.equals(state) && !RELEASED_EXTERNALLY.equals(state);
    }

    public static String screen(String state) {
        if (RELEASED_EXTERNALLY.equals(state)) {
            return "S10b";
        }
        return null;
    }
}
