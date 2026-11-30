package com.v2.carddemo.cbact04c;

import java.math.BigDecimal;
import java.math.BigInteger;

/** Zoned-decimal (overpunch, -fsign=EBCDIC) decode/encode for PIC S9(n)V9(m) DISPLAY fields. */
public final class Zoned {
    private static final String POS = "{ABCDEFGHI";
    private static final String NEG = "}JKLMNOPQR";

    private Zoned() {}

    /** Decodes a signed zoned field with {@code scale} implied decimals. Non-digit bytes count as 0. */
    public static BigDecimal decode(String field, int scale) {
        if (field.isEmpty()) {
            return BigDecimal.ZERO.setScale(scale);
        }
        char last = field.charAt(field.length() - 1);
        boolean negative = false;
        int lastDigit;
        int p = POS.indexOf(last);
        int n = NEG.indexOf(last);
        if (p >= 0) {
            lastDigit = p;
        } else if (n >= 0) {
            lastDigit = n;
            negative = true;
        } else {
            lastDigit = Character.isDigit(last) ? last - '0' : 0;
        }
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < field.length() - 1; i++) {
            char c = field.charAt(i);
            digits.append(c >= '0' && c <= '9' ? c : '0');
        }
        digits.append((char) ('0' + lastDigit));
        BigInteger unscaled = new BigInteger(digits.toString());
        return new BigDecimal(negative ? unscaled.negate() : unscaled, scale);
    }

    /**
     * Encodes {@code value} into {@code digits} digits with {@code scale} decimals. Extra decimals are
     * truncated and high-order digits are dropped (modulo 10^digits), as COBOL does without SIZE ERROR.
     */
    public static String encode(BigDecimal value, int digits, int scale) {
        BigInteger unscaled = value.setScale(scale, java.math.RoundingMode.DOWN).unscaledValue();
        boolean negative = unscaled.signum() < 0;
        BigInteger mod = unscaled.abs().mod(BigInteger.TEN.pow(digits));
        String s = mod.toString();
        s = "0".repeat(digits - s.length()) + s;
        if (mod.signum() == 0) {
            negative = false;
        }
        int d = s.charAt(digits - 1) - '0';
        return s.substring(0, digits - 1) + (negative ? NEG : POS).charAt(d);
    }

    /** Reduces {@code value} modulo 10^intDigits on the integer part, keeping sign and scale. */
    public static BigDecimal wrap(BigDecimal value, int digits, int scale) {
        return decode(encode(value, digits, scale), scale);
    }
}
