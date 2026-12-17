package com.v2.carddemo.cbact04c;

import java.math.BigDecimal;
import java.math.BigInteger;

/** COBOL zoned-decimal (DISPLAY, SIGN TRAILING overpunch) codec. */
final class Zoned {
    private static final String POS = "{ABCDEFGHI";
    private static final String NEG = "}JKLMNOPQR";

    private Zoned() {}

    /** Decodes {@code text} (digits, last byte carries the sign) with {@code scale} implied decimals. */
    static BigDecimal decode(String text, int scale) {
        char last = text.charAt(text.length() - 1);
        boolean negative = false;
        int digit;
        if (POS.indexOf(last) >= 0) {
            digit = POS.indexOf(last);
        } else if (NEG.indexOf(last) >= 0) {
            digit = NEG.indexOf(last);
            negative = true;
        } else {
            digit = last - '0';
        }
        BigInteger n = new BigInteger(text.substring(0, text.length() - 1) + digit);
        return new BigDecimal(negative ? n.negate() : n, scale);
    }

    /** High-order truncation to {@code intDigits} integer digits (no size error), keeping the sign. */
    static BigDecimal truncate(BigDecimal v, int intDigits, int scale) {
        BigInteger mod = BigInteger.TEN.pow(intDigits + scale);
        BigInteger u = v.setScale(scale, java.math.RoundingMode.DOWN).unscaledValue();
        BigInteger r = u.abs().mod(mod);
        return new BigDecimal(u.signum() < 0 ? r.negate() : r, scale);
    }

    /** Encodes to {@code intDigits + scale} bytes, truncating high-order digits. Zero is always positive. */
    static String encode(BigDecimal v, int intDigits, int scale) {
        BigDecimal t = truncate(v, intDigits, scale);
        int width = intDigits + scale;
        String digits = String.format("%0" + width + "d", t.unscaledValue().abs());
        int d = digits.charAt(width - 1) - '0';
        char sign = (t.signum() < 0 ? NEG : POS).charAt(d);
        return digits.substring(0, width - 1) + sign;
    }
}
