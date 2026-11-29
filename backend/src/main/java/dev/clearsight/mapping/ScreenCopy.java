package dev.clearsight.mapping;

import java.util.ArrayList;
import java.util.List;

import dev.clearsight.data.model.Kobo;
import dev.clearsight.data.model.PollTransition;

/**
 * ASCII glasses copy. Each line is at most 29 characters and a screen is at most
 * 139, which sits inside the 30 / 180 acceptance limits. The naira glyph is never used.
 */
public final class ScreenCopy {

    public static final int MAX_LINE = 29;
    public static final int MAX_SCREEN = 139;

    private ScreenCopy() {
    }

    public record View(
            String state,
            String reason,
            String orderId,
            String buyer,
            String payer,
            String quantity,
            Long amountKobo,
            Long paidKobo,
            Integer namePercent,
            boolean armed,
            String noticeWat) {
    }

    public record Card(
            String id,
            String header,
            String body,
            String hint,
            boolean releaseLocked,
            String click,
            String longPress) {

        public int characters() {
            return header.length() + body.length() + hint.length();
        }

        public List<String> lines() {
            List<String> all = new ArrayList<>();
            all.add(header);
            if (!body.isEmpty()) {
                all.addAll(List.of(body.split("\n", -1)));
            }
            all.add(hint);
            return all;
        }
    }

    public static String shortenName(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        String[] tokens = name.trim().split("\\s+");
        String built;
        if (tokens.length <= 2) {
            built = String.join(" ", tokens);
        } else {
            StringBuilder builder = new StringBuilder();
            builder.append(tokens[0]).append(' ').append(tokens[1]);
            for (int i = 2; i < tokens.length; i++) {
                if (!tokens[i].isEmpty()) {
                    builder.append(' ').append(tokens[i].charAt(0)).append('.');
                }
            }
            built = builder.toString();
        }
        if (built.length() <= 20) {
            return built;
        }
        return built.substring(0, 19) + ".";
    }

    public static String idFor(String state, String reason, boolean noticeSent, boolean armed) {
        if (noticeSent && PollTransition.BLOCKED.equals(state)) {
            return "S4b";
        }
        if (PollTransition.AWAITING_PAYMENT.equals(state) || PollTransition.CHECKING.equals(state)) {
            return "S2";
        }
        if (PollTransition.BUYER_MARKED_PAID.equals(state)) {
            return "S3";
        }
        if (PollTransition.BLOCKED.equals(state)) {
            if ("R1".equals(reason)) {
                return "S5";
            }
            if ("R3".equals(reason)) {
                return "S6";
            }
            if ("R4".equals(reason)) {
                return "S6b";
            }
            return "S4";
        }
        if (PollTransition.REVIEW.equals(state)) {
            return "S7";
        }
        if (PollTransition.SAFE.equals(state)) {
            return armed ? "S8c" : "S8";
        }
        if (PollTransition.RELEASED.equals(state)) {
            return "S10";
        }
        if (PollTransition.RELEASED_EXTERNALLY.equals(state)) {
            return "S10b";
        }
        if (PollTransition.RELEASE_FAILED.equals(state)) {
            return "S11";
        }
        return "S1";
    }

    public static Card empty() {
        return card("S1", "CLEARSIGHT", List.of("No open orders", "Swipe when one arrives"), "Double press: exit", true, null, null);
    }

    public static Card offline() {
        return card("S12", "OFFLINE", List.of("No connection", "Release is locked"), "Waiting for the server", true, null, null);
    }

    public static Card holding() {
        return card("S9", "HOLDING", List.of("Hold to release", "[##########]"), "Keep holding", true, null, null);
    }

    public static Card render(View view) {
        String last4 = last4(view.orderId());
        String buyer = shortenName(view.buyer());
        String payer = shortenName(view.payer());
        String money = view.amountKobo() == null ? "--" : "NGN " + Kobo.formatNgn(view.amountKobo());
        String buyerLine = "Buyer: " + buyer;
        if (view.noticeWat() != null && PollTransition.BLOCKED.equals(view.state())) {
            return card("S4b", "BLOCKED", List.of(
                    "Notice sent " + view.noticeWat(),
                    "Third-party payment flagged",
                    "Refund via your bank",
                    "Order " + last4 + " stays locked"), "Swipe: next order", true, null, null);
        }
        if (PollTransition.AWAITING_PAYMENT.equals(view.state())) {
            return card("S2", "ORDER " + last4 + " LOCKED", List.of(
                    "SELL " + quantity(view.quantity()) + " USDT",
                    money,
                    buyerLine,
                    "Waiting for bank credit"), "Swipe: next order", true, null, null);
        }
        if (PollTransition.BUYER_MARKED_PAID.equals(view.state())) {
            return card("S3", "BUYER SAYS PAID", List.of(
                    "No bank credit yet",
                    "Screenshots don't count",
                    "Order " + last4,
                    money,
                    buyerLine), "Locked. Swipe: next", true, null, null);
        }
        if (PollTransition.CHECKING.equals(view.state())) {
            return card("S2", "CHECKING", List.of("Matching the bank credit", "Order " + last4, buyerLine),
                    "Swipe: next order", true, null, null);
        }
        if (PollTransition.BLOCKED.equals(view.state())) {
            return blocked(view, last4, buyerLine, payer, money);
        }
        if (PollTransition.REVIEW.equals(view.state())) {
            String score = view.namePercent() == null ? "REVIEW" : "CLOSE MATCH " + view.namePercent() + "%";
            return card("S7", "REVIEW", List.of(score, buyerLine, "Paid by: " + payer, "Check the full name"),
                    "Swipe: next order", true, null, null);
        }
        if (PollTransition.SAFE.equals(view.state()) && view.armed()) {
            return card("S8c", "CONFIRM", List.of(
                    "Press again within 5s",
                    "Order " + last4,
                    money,
                    buyerLine), "Press again, or wait", false, "CONFIRM_RELEASE", null);
        }
        if (PollTransition.SAFE.equals(view.state())) {
            return card("S8", "SAFE", List.of("Checks passed", buyerLine, money, "Hold 2s to release"),
                    "Hold 2s, or press twice", false, "ARM_CONFIRM", "RELEASE");
        }
        if (PollTransition.RELEASED.equals(view.state())) {
            return card("S10", "RELEASED", List.of("USDT released", "Order " + last4, money, "DEMO"),
                    "Swipe: next order", true, null, null);
        }
        if (PollTransition.RELEASED_EXTERNALLY.equals(view.state())) {
            return card("S10b", "ALREADY DONE", List.of(
                    "Released outside Clearsight",
                    "No release was sent",
                    "Order " + last4), "Swipe: next order", true, null, null);
        }
        if (PollTransition.RELEASE_FAILED.equals(view.state())) {
            return card("S11", "FAILED", List.of("Order " + last4, "USDT was not released", "Press to re-check"),
                    "Press: re-check", true, "RECHECK", null);
        }
        return card("S2", "ORDER " + last4, List.of(money, buyerLine), "Swipe: next order", true, null, null);
    }

    public static List<Card> fixtureCards() {
        String buyer = "ADEBAYO OLUWASEUN KEHINDE";
        String order = "1900000000000004821";
        long amount = 18_600_000L;
        List<Card> cards = new ArrayList<>();
        cards.add(render(new View(PollTransition.AWAITING_PAYMENT, null, order, buyer, null, "120", amount, null, null, false, null)));
        cards.add(render(new View(PollTransition.BUYER_MARKED_PAID, null, order, buyer, null, "120", amount, null, null, false, null)));
        cards.add(render(new View(PollTransition.CHECKING, null, order, buyer, null, "120", amount, null, null, false, null)));
        cards.add(render(new View(PollTransition.BLOCKED, "R2", order, buyer, buyer, "120", amount, amount, 62, false, null)));
        cards.add(render(new View(PollTransition.BLOCKED, "R2", order, buyer, "CHIDI OKAFOR", "120", amount, amount, 62, false, "20:41")));
        cards.add(render(new View(PollTransition.BLOCKED, "R1", order, buyer, buyer, "150", 23_250_000L, 22_650_000L, null, false, null)));
        cards.add(render(new View(PollTransition.BLOCKED, "R3", order, buyer, buyer, "80", 12_400_000L, 12_400_000L, null, false, null)));
        cards.add(render(new View(PollTransition.BLOCKED, "R4", order, buyer, buyer, "80", 12_400_000L, 12_400_000L, null, false, null)));
        cards.add(render(new View(PollTransition.REVIEW, "R2", order, buyer, buyer, "50", 7_750_000L, 7_750_000L, 90, false, null)));
        cards.add(render(new View(PollTransition.SAFE, null, order, buyer, buyer, "100", 15_500_000L, 15_500_000L, 95, false, null)));
        cards.add(render(new View(PollTransition.SAFE, null, order, buyer, buyer, "100", 15_500_000L, 15_500_000L, 95, true, null)));
        cards.add(render(new View(PollTransition.RELEASED, null, order, buyer, null, "120", amount, null, null, false, null)));
        cards.add(render(new View(PollTransition.RELEASED_EXTERNALLY, null, order, buyer, null, "80", 12_400_000L, null, null, false, null)));
        cards.add(render(new View(PollTransition.RELEASE_FAILED, null, order, buyer, null, "120", amount, null, null, false, null)));
        cards.add(empty());
        cards.add(offline());
        cards.add(holding());
        return cards;
    }

    private static Card blocked(View view, String last4, String buyerLine, String payer, String money) {
        String reason = view.reason() == null ? "" : view.reason();
        if ("R1".equals(reason) && view.amountKobo() != null && view.paidKobo() != null) {
            long diff = Math.abs(view.amountKobo() - view.paidKobo());
            String gap = (view.paidKobo() > view.amountKobo() ? "Over: NGN " : "Short: NGN ") + Kobo.formatNgn(diff);
            return card("S5", "BLOCKED", List.of(
                    "AMOUNT MISMATCH",
                    "Paid: NGN " + Kobo.formatNgn(view.paidKobo()),
                    "Exp: NGN " + Kobo.formatNgn(view.amountKobo()),
                    gap,
                    buyerLine), "Press: send buyer notice", true, "SEND_NOTICE", null);
        }
        if ("R3".equals(reason)) {
            return card("S6", "BLOCKED", List.of("PAYMENT ALREADY USED", "Matched an earlier order", buyerLine),
                    "Press: send buyer notice", true, "SEND_NOTICE", null);
        }
        if ("R4".equals(reason)) {
            return card("S6b", "BLOCKED", List.of("TRANSFER TOO OLD", "Paid before this order", "Order " + last4, buyerLine),
                    "Press: send buyer notice", true, "SEND_NOTICE", null);
        }
        String score = view.namePercent() == null ? "NAME MISMATCH" : "NAME MISMATCH (" + view.namePercent() + "%)";
        return card("S4", "BLOCKED", List.of(score, "Paid by: " + payer, buyerLine, "Amount " + money + " OK"),
                "Press: send buyer notice", true, "SEND_NOTICE", null);
    }

    private static Card card(String id, String header, List<String> lines, String hint, boolean locked, String click, String longPress) {
        String fittedHeader = fit(header);
        String fittedHint = fit(hint);
        List<String> body = new ArrayList<>();
        for (String line : lines) {
            body.add(fit(line));
        }
        while (fittedHeader.length() + fittedHint.length() + bodyLength(body) > MAX_SCREEN && body.size() > 1) {
            body.remove(body.size() - 1);
        }
        return new Card(id, fittedHeader, String.join("\n", body), fittedHint, locked, click, longPress);
    }

    private static int bodyLength(List<String> body) {
        int total = 0;
        for (String line : body) {
            total += line.length();
        }
        if (body.size() > 1) {
            total += body.size() - 1;
        }
        return total;
    }

    private static String fit(String line) {
        StringBuilder ascii = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char value = line.charAt(i);
            if (value >= 32 && value < 127) {
                ascii.append(value);
            }
        }
        if (ascii.length() <= MAX_LINE) {
            return ascii.toString();
        }
        return ascii.substring(0, MAX_LINE - 1) + ".";
    }

    private static String last4(String orderId) {
        if (orderId == null || orderId.length() < 4) {
            return "----";
        }
        return orderId.substring(orderId.length() - 4);
    }

    private static String quantity(String quantity) {
        if (quantity == null || quantity.isBlank()) {
            return "--";
        }
        return quantity.length() > 8 ? quantity.substring(0, 8) : quantity;
    }
}
