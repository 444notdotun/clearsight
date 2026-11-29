package dev.clearsight.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class RulesEngineTest {

    private static final String BUYER = "ADEBAYO OLUWASEUN KEHINDE";

    @Test
    void ac27NameBuckets() {
        assertThat(NameScorer.score("CHIDI OKAFOR", BUYER).bucket()).isEqualTo("FAIL");
        assertThat(NameScorer.score("A. O. KEHINDE", BUYER).bucket()).isEqualTo("CLOSE");
        assertThat(NameScorer.score("A. O. KEHINDE", BUYER).thousandths()).isEqualTo(900);
        assertThat(NameScorer.score("KEHINDE ADEBAYO O.", BUYER).bucket()).isEqualTo("PASS");
        assertThat(NameScorer.score("Adébáyọ̀ Olúwaṣeun Kẹ́hìndé", BUYER).bucket()).isEqualTo("PASS");
        assertThat(NameScorer.score("ADEBAYO TOLULOPE", BUYER).bucket()).isEqualTo("FAIL");
        assertThat(NameScorer.score("EZE NGOZI A.", "NGOZI ADAEZE EZE").thousandths()).isEqualTo(950);
    }

    @Test
    void ac28AmountMismatchNamesTheDifference() {
        RulesEngine.Verdict verdict = new RulesEngine().evaluate(sample(18_000_000, 18_600_000, BUYER, false, "payment"));
        RulesEngine.Check amount = verdict.checks().stream().filter(check -> check.rule().equals("R1")).findFirst().orElseThrow();
        assertThat(amount.result()).isEqualTo("FAIL");
        assertThat(amount.detail()).contains("paid=18000000", "expected=18600000", "diff=600000");
    }

    @Test
    void ac29MemoLexicon() {
        assertThat(RulesEngine.crypto("USDT payment")).isTrue();
        assertThat(RulesEngine.crypto("NIP/FT payment")).isFalse();
        assertThat(RulesEngine.crypto("TRUSTED SUPPLIES")).isFalse();
    }

    @Test
    void ac30EveryCombinationFollowsTheOutcomeTable() {
        String[] r1 = {"PASS", "FAIL"};
        String[] r2 = {"PASS", "CLOSE", "FAIL"};
        String[] binary = {"PASS", "FAIL"};
        String[] r5 = {"PASS", "WARN"};
        for (String a : r1) {
            for (String b : r2) {
                for (String c : binary) {
                    for (String d : binary) {
                        for (String e : r5) {
                            List<RulesEngine.Check> checks = List.of(
                                    new RulesEngine.Check("R1", a, ""),
                                    new RulesEngine.Check("R2", b, ""),
                                    new RulesEngine.Check("R3", c, ""),
                                    new RulesEngine.Check("R4", d, ""),
                                    new RulesEngine.Check("R5", e, ""));
                            boolean fail = List.of(a, b, c, d).contains("FAIL");
                            boolean soft = "CLOSE".equals(b) || "WARN".equals(e);
                            String expected = fail ? "BLOCKED" : soft ? "REVIEW" : "SAFE";
                            assertThat(RulesEngine.outcome(checks)).isEqualTo(expected);
                        }
                    }
                }
            }
        }
    }

    @Test
    void ac31EngineThrowBecomesRulesError() {
        RulesEngine engine = new RulesEngine((payer, buyer) -> {
            throw new IllegalStateException("boom");
        });
        RulesEngine.Verdict verdict = engine.evaluate(sample(1, 1, BUYER, false, "payment"));
        assertThat(verdict.outcome()).isEqualTo("BLOCKED");
        assertThat(verdict.rulesError()).isTrue();
    }

    @Test
    void ac26FixtureIsReportedAndNotGated() {
        NameFixtureReport.Result result = NameFixtureReport.evaluate();
        assertThat(result.total()).isEqualTo(60);
        assertThat(result.hits()).isBetween(0, 60);
        assertThat(new ArrayList<>(NameFixtureReport.pairs())).hasSize(60);
    }

    private static RulesEngine.Input sample(long paid, long expected, String payer, boolean reused, String narration) {
        Instant created = Instant.parse("2026-11-28T12:00:00Z");
        return new RulesEngine.Input(paid, expected, payer, BUYER, reused, created, created, narration);
    }
}
