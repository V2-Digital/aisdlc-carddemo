package com.v2.carddemo.cbact04c;

import java.math.BigDecimal;
import java.math.BigInteger;

/** Signed zoned-decimal (EBCDIC overpunch) codec: {A-I = +0..9, }J-R = -0..9. */
public final class Zoned {
    private static final String POS = "{ABCDEFGHI";
    private static final String NEG = "}JKLMNOPQR";

    private Zoned() {}

    public static BigDecimal decode(String field, int scale) {
        int n = field.length();
        char last = field.charAt(n - 1);
        int p = POS.indexOf(last);
        int q = NEG.indexOf(last);
        int d;
        boolean neg = false;
        if (p >= 0) {
            d = p;
        } else if (q >= 0) {
            d = q;
            neg = true;
        } else if (last >= '0' && last <= '9') {
            d = last - '0';
        } else {
            throw new IllegalArgumentException("bad zoned decimal: " + field);
        }
        BigInteger u = new BigInteger(field.substring(0, n - 1) + d);
        return new BigDecimal(neg ? u.negate() : u, scale);
    }

    /** Keeps the low-order {@code digits} digits (silent truncation, D4); sign is kept unless the result is zero. */
    public static BigDecimal truncate(BigDecimal v, int digits, int scale) {
        BigInteger u = v.movePointRight(scale).toBigInteger();
        BigInteger m = u.abs().mod(BigInteger.TEN.pow(digits));
        return new BigDecimal(u.signum() < 0 ? m.negate() : m, scale);
    }

    public static String encode(BigDecimal v, int digits, int scale) {
        BigInteger u = truncate(v, digits, scale).unscaledValue();
        String s = String.format("%0" + digits + "d", u.abs());
        int d = s.charAt(digits - 1) - '0';
        char c = u.signum() < 0 ? NEG.charAt(d) : POS.charAt(d);
        return s.substring(0, digits - 1) + c;
    }
}
