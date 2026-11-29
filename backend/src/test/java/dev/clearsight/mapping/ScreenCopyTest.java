package dev.clearsight.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ScreenCopyTest {

    @Test
    void ac40LongestFixtureNamesStayInsideTheLayout() {
        assertThat(ScreenCopy.shortenName("ADEBAYO OLUWASEUN KEHINDE")).isEqualTo("ADEBAYO OLUWASEUN K.");
        assertThat(ScreenCopy.fixtureCards()).isNotEmpty();
        for (ScreenCopy.Card card : ScreenCopy.fixtureCards()) {
            assertThat(card.characters()).as(card.id()).isLessThanOrEqualTo(180).isLessThanOrEqualTo(ScreenCopy.MAX_SCREEN);
            for (String line : card.lines()) {
                assertThat(line.length()).as(card.id() + " [" + line + "]").isLessThanOrEqualTo(30).isLessThanOrEqualTo(29);
                assertThat(line.chars().allMatch(ch -> ch >= 32 && ch < 127)).as(line).isTrue();
                assertThat(line).doesNotContain("₦");
            }
        }
        assertThat(body("S4")).contains("NAME MISMATCH").contains("ADEBAYO OLUWASEUN K.");
        assertThat(body("S5")).contains("AMOUNT MISMATCH").contains("226,500.00").contains("232,500.00");
        assertThat(body("S8")).contains("Checks passed").contains("ADEBAYO OLUWASEUN K.");
        assertThat(body("S8c")).contains("within 5s");
        assertThat(header("S10")).isEqualTo("RELEASED");
        assertThat(body("S10b")).contains("outside");
        assertThat(body("S4b")).contains("Notice sent 20:41");
        assertThat(body("S6")).contains("ALREADY USED");
        assertThat(body("S6b")).contains("TOO OLD");
    }

    private static String body(String id) {
        return ScreenCopy.fixtureCards().stream().filter(card -> card.id().equals(id)).findFirst().orElseThrow().body();
    }

    private static String header(String id) {
        return ScreenCopy.fixtureCards().stream().filter(card -> card.id().equals(id)).findFirst().orElseThrow().header();
    }
}
