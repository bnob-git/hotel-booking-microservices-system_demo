package com.hotel.booking.partner;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Detects primary account numbers (13-19 digits, optional spaces/dashes, Luhn-valid)
 * in raw partner payloads so they can be rejected before parsing or logging (PCI DSS 3.3/3.4).
 */
public final class CardDataGuard {

    private static final Pattern CANDIDATE = Pattern.compile("(?<!\\d)(?:\\d[ -]?){12,18}\\d(?!\\d)");

    private CardDataGuard() {
    }

    public static boolean containsPan(String text) {
        if (text == null) {
            return false;
        }
        Matcher m = CANDIDATE.matcher(text);
        while (m.find()) {
            String digits = m.group().replaceAll("[ -]", "");
            if (digits.length() >= 13 && digits.length() <= 19 && luhn(digits)) {
                return true;
            }
        }
        return false;
    }

    static boolean luhn(String digits) {
        int sum = 0;
        boolean dbl = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (dbl) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            dbl = !dbl;
        }
        return sum % 10 == 0;
    }
}
