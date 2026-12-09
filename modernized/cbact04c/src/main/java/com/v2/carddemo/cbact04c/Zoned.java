package com.v2.carddemo.cbact04c;

import java.math.BigDecimal;
import java.math.BigInteger;

/** Zoned decimal with trailing overpunch sign ({A-I = +0..9, }J-R = -0..9), as GnuCOBOL -fsign=EBCDIC. */
final class Zoned {
    private static final String POS = "{ABCDEFGHI";
    private static final String NEG = "}JKLMNOPQR";

    private Zoned() {}

    /** Decodes {@code s} (all digits, last one carries the sign) with {@code scale} implied decimals. */
    static BigDecimal decode(String s, int scale) {
        char last = s.charAt(s.length() - 1);
        int p = POS.indexOf(last);
        int n = NEG.indexOf(last);
        boolean neg = n >= 0;
        int d = neg ? n : p;
        if (d < 0) { // plain digit: unsigned
            d = last - '0';
        }
        BigInteger v = new BigInteger(s.substring(0, s.length() - 1) + d);
        return new BigDecimal(neg ? v.negate() : v, scale);
    }

    /** Encodes {@code v} into {@code len} chars; high-order digits beyond len are dropped (no SIZE ERROR). */
    static String encode(BigDecimal v, int len, int scale) {
        BigInteger u = v.setScale(scale, java.math.RoundingMode.DOWN).unscaledValue();
        boolean neg = u.signum() < 0;
        String digits = u.abs().toString();
        if (digits.length() > len) {
            digits = digits.substring(digits.length() - len);
        }
        digits = "0".repeat(len - digits.length()) + digits;
        char last = (neg ? NEG : POS).charAt(digits.charAt(len - 1) - '0');
        return digits.substring(0, len - 1) + last;
    }

    /** Truncates to the value a S9(int).9(scale) field can hold (high-order truncation, toward zero). */
    static BigDecimal fit(BigDecimal v, int len, int scale) {
        return decode(encode(v, len, scale), scale);
    }
}
