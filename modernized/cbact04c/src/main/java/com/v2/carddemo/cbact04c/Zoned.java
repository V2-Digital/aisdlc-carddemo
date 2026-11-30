package com.v2.carddemo.cbact04c;

import java.math.BigDecimal;
import java.math.BigInteger;

/** Zoned decimal with trailing overpunch sign ({, A-I = +0..9; }, J-R = -0..9). */
public final class Zoned {
    private static final String POS = "{ABCDEFGHI";
    private static final String NEG = "}JKLMNOPQR";

    private Zoned() {}

    /** Decodes {@code s} (digits, last byte overpunched) with {@code scale} implied decimals. */
    public static BigDecimal decode(String s, int scale) {
        int n = s.length();
        char last = s.charAt(n - 1);
        boolean neg = false;
        int d;
        if (POS.indexOf(last) >= 0) {
            d = POS.indexOf(last);
        } else if (NEG.indexOf(last) >= 0) {
            d = NEG.indexOf(last);
            neg = true;
        } else {
            d = Character.digit(last, 10);
            if (d < 0) throw new IllegalArgumentException("bad zoned value: " + s);
        }
        BigInteger v = new BigInteger(s.substring(0, n - 1) + d);
        if (neg) v = v.negate();
        return new BigDecimal(v, scale);
    }

    /** Encodes into {@code digits} bytes, dropping high-order digits. Zero is always positive. */
    public static String encode(BigDecimal v, int digits, int scale) {
        BigInteger u = v.setScale(scale, java.math.RoundingMode.DOWN).unscaledValue();
        boolean neg = u.signum() < 0;
        u = u.abs().mod(BigInteger.TEN.pow(digits));
        String s = String.format("%0" + digits + "d", u);
        int last = s.charAt(digits - 1) - '0';
        char c = (neg && u.signum() != 0) ? NEG.charAt(last) : POS.charAt(last);
        return s.substring(0, digits - 1) + c;
    }

    /** Value as the COBOL field would hold it after a store: truncated to scale, high digits dropped. */
    public static BigDecimal fit(BigDecimal v, int digits, int scale) {
        BigInteger u = v.setScale(scale, java.math.RoundingMode.DOWN).unscaledValue();
        BigInteger m = u.abs().mod(BigInteger.TEN.pow(digits));
        return new BigDecimal(u.signum() < 0 ? m.negate() : m, scale);
    }
}
