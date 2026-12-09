package com.eveningcodes.payops.common;

import java.math.BigInteger;
import java.util.Locale;

/** IBAN structural validation (length + ISO 13616 mod-97 checksum). */
public final class Iban {

    private Iban() {}

    public static boolean looksLikeIban(String s) {
        if (s == null) {
            return false;
        }
        String t = s.replace(" ", "").toUpperCase(Locale.ROOT);
        return t.length() >= 15 && t.length() <= 34 && Character.isLetter(t.charAt(0)) && Character.isLetter(t.charAt(1));
    }

    public static boolean isValid(String iban) {
        if (!looksLikeIban(iban)) {
            return false;
        }
        String s = iban.replace(" ", "").toUpperCase(Locale.ROOT);
        String rearranged = s.substring(4) + s.substring(0, 4);
        StringBuilder digits = new StringBuilder();
        for (char c : rearranged.toCharArray()) {
            if (Character.isDigit(c)) {
                digits.append(c);
            } else if (c >= 'A' && c <= 'Z') {
                digits.append(c - 'A' + 10);
            } else {
                return false;
            }
        }
        return new BigInteger(digits.toString()).mod(BigInteger.valueOf(97)).intValue() == 1;
    }
}
