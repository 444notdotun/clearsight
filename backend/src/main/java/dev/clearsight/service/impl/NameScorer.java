package dev.clearsight.service.impl;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class NameScorer {

    private NameScorer() {
    }

    public record Score(int thousandths, String bucket, int percent) {
        public static Score of(int thousandths) {
            int percent = thousandths / 10;
            String bucket = thousandths >= 920 ? "PASS" : thousandths >= 800 ? "CLOSE" : "FAIL";
            return new Score(thousandths, bucket, percent);
        }

        public double value() {
            return thousandths / 1000.0;
        }
    }

    public static Score score(String payer, String buyer) {
        List<String> paidTokens = tokens(payer);
        List<String> buyerTokens = tokens(buyer);
        int paid = average(paidTokens, buyerTokens);
        int expected = average(buyerTokens, paidTokens);
        return Score.of((paid + expected) / 2);
    }

    public static List<String> tokens(String name) {
        String normalized = Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT);
        String[] parts = normalized.split("[^A-Z]+");
        List<String> tokens = new ArrayList<>();
        for (String part : parts) {
            if (!part.isBlank()) {
                tokens.add(part);
            }
        }
        return tokens;
    }

    private static int average(List<String> left, List<String> right) {
        if (left.isEmpty()) {
            return 0;
        }
        boolean[] used = new boolean[right.size()];
        int[] assigned = new int[left.size()];
        for (int i = 0; i < left.size(); i++) {
            assigned[i] = -1;
            for (int j = 0; j < right.size(); j++) {
                if (!used[j] && left.get(i).equals(right.get(j))) {
                    used[j] = true;
                    assigned[i] = 1000;
                    break;
                }
            }
        }
        for (int i = 0; i < left.size(); i++) {
            if (assigned[i] != -1) {
                continue;
            }
            for (int j = 0; j < right.size(); j++) {
                if (!used[j] && initial(left.get(i), right.get(j))) {
                    used[j] = true;
                    assigned[i] = 850;
                    break;
                }
            }
            if (assigned[i] == -1) {
                assigned[i] = 0;
            }
        }
        int total = 0;
        for (int value : assigned) {
            total += value;
        }
        return total / left.size();
    }

    private static boolean initial(String left, String right) {
        if (left.length() == 1 && right.length() > 1 && right.startsWith(left)) {
            return true;
        }
        return right.length() == 1 && left.length() > 1 && left.startsWith(right);
    }
}
