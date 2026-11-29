package dev.clearsight.service.impl;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiFunction;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import dev.clearsight.service.Rules;

@Component
public class RulesEngine implements Rules {

    private static final Logger log = LoggerFactory.getLogger(RulesEngine.class);
    private static final Set<String> CRYPTO = Set.of(
            "USDT", "USDC", "BTC", "ETH", "BNB", "CRYPTO", "BITCOIN", "ETHEREUM", "TRON", "TRX", "SOL", "DOGE");
    private static final List<String> BLOCK_PRIORITY = List.of("R3", "R1", "R2", "R4");

    private final BiFunction<String, String, NameScorer.Score> names;

    @Autowired
    public RulesEngine() {
        this(NameScorer::score);
    }

    public RulesEngine(BiFunction<String, String, NameScorer.Score> names) {
        this.names = names;
    }

    public record Check(String rule, String result, String detail) {
    }

    public record Verdict(String outcome, String reason, int nameThousandths, List<Check> checks) {
        public static Verdict error() {
            return new Verdict("BLOCKED", "RULES_ERROR", 0, List.of(new Check("R0", "FAIL", "RULES_ERROR")));
        }

        public boolean rulesError() {
            return "RULES_ERROR".equals(reason);
        }
    }

    public record Input(
            long paidKobo,
            Long expectedKobo,
            String payerName,
            String buyerName,
            boolean reused,
            Instant paidAt,
            Instant orderCreatedAt,
            String narration) {
    }

    public Verdict evaluate(Input input) {
        try {
            return score(input);
        } catch (RuntimeException ex) {
            log.warn("rules failed");
            return Verdict.error();
        }
    }

    public static String outcome(List<Check> checks) {
        if (checks.stream().anyMatch(check -> "FAIL".equals(check.result()))) {
            return "BLOCKED";
        }
        if (checks.stream().anyMatch(check -> "CLOSE".equals(check.result()) || "WARN".equals(check.result()))) {
            return "REVIEW";
        }
        return "SAFE";
    }

    private Verdict score(Input input) {
        List<Check> checks = new ArrayList<>();
        if (input.expectedKobo() == null || input.paidKobo() != input.expectedKobo()) {
            long expected = input.expectedKobo() == null ? 0 : input.expectedKobo();
            long diff = Math.abs(input.paidKobo() - expected);
            checks.add(new Check("R1", "FAIL",
                    "paid=" + input.paidKobo() + " expected=" + expected + " diff=" + diff));
        } else {
            checks.add(new Check("R1", "PASS", "exact"));
        }
        NameScorer.Score name = names.apply(input.payerName(), input.buyerName());
        checks.add(new Check("R2", name.bucket(),
                "score=" + String.format(Locale.US, "%.3f", name.value()) + " percent=" + name.percent()));
        checks.add(new Check("R3", input.reused() ? "FAIL" : "PASS", input.reused() ? "reused" : "new"));
        boolean inTime = input.paidAt() != null && input.orderCreatedAt() != null
                && !input.paidAt().isBefore(input.orderCreatedAt().minus(Duration.ofSeconds(60)));
        checks.add(new Check("R4", inTime ? "PASS" : "FAIL", inTime ? "in time" : "old transfer"));
        boolean crypto = crypto(input.narration());
        checks.add(new Check("R5", crypto ? "WARN" : "PASS", crypto ? "crypto memo" : "clean"));
        String outcome = outcome(checks);
        String reason = reason(outcome, checks);
        return new Verdict(outcome, reason, name.thousandths(), checks);
    }

    static boolean crypto(String narration) {
        for (String token : NameScorer.tokens(narration)) {
            if (CRYPTO.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static String reason(String outcome, List<Check> checks) {
        if ("BLOCKED".equals(outcome)) {
            for (String rule : BLOCK_PRIORITY) {
                for (Check check : checks) {
                    if (rule.equals(check.rule()) && "FAIL".equals(check.result())) {
                        return rule;
                    }
                }
            }
            return "RULES_ERROR";
        }
        if ("REVIEW".equals(outcome)) {
            for (Check check : checks) {
                if ("R2".equals(check.rule()) && "CLOSE".equals(check.result())) {
                    return "R2";
                }
            }
            return "R5";
        }
        return null;
    }
}
