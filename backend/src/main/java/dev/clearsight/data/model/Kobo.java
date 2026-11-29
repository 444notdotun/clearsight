package dev.clearsight.data.model;

import java.math.BigDecimal;

public final class Kobo {

    private Kobo() {
    }

    public static long fromNaira(String amount) {
        return new BigDecimal(amount.trim()).movePointRight(2).longValueExact();
    }

    public static String formatNgn(long kobo) {
        boolean negative = kobo < 0;
        long abs = Math.abs(kobo);
        long naira = abs / 100;
        long fraction = abs % 100;
        return (negative ? "-" : "") + group(naira) + "." + (fraction < 10 ? "0" : "") + fraction;
    }

    private static String group(long naira) {
        String digits = Long.toString(naira);
        StringBuilder grouped = new StringBuilder();
        int count = 0;
        for (int i = digits.length() - 1; i >= 0; i--) {
            if (count > 0 && count % 3 == 0) {
                grouped.append(',');
            }
            grouped.append(digits.charAt(i));
            count++;
        }
        return grouped.reverse().toString();
    }
}
