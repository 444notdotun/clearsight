package dev.clearsight.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

class EvidencePdfTest {

    @Test
    void onePageIsDemoAndNotLegalAdvice() {
        byte[] pdf = EvidencePdf.onePage(List.of(
                "DEMO",
                "Simulated evidence pack. Not legal advice.",
                "Clearsight never holds funds.",
                "Order 4790",
                "Receiving account ****0902",
                "Buyer (A. O. Kehinde)"));
        String text = new String(pdf, StandardCharsets.ISO_8859_1);
        assertThat(text).startsWith("%PDF-1.4");
        assertThat(text).contains("/Count 1");
        assertThat(text).contains("DEMO");
        assertThat(text).contains("Not legal advice.");
        assertThat(text).contains("****0902");
        assertThat(text).contains("\\(A. O. Kehinde\\)");
        assertThat(text.toLowerCase()).doesNotContain("freeze");
        assertThat(count(text, "/Type /Page ")).isEqualTo(1);
    }

    private static int count(String text, String token) {
        int found = 0;
        int from = 0;
        while (true) {
            int at = text.indexOf(token, from);
            if (at < 0) {
                return found;
            }
            found++;
            from = at + token.length();
        }
    }
}
