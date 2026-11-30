package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ZonedTest {
    @Test
    void roundTripsAllTwentySignCharacters() {
        String pos = "{ABCDEFGHI", neg = "}JKLMNOPQR";
        for (int d = 0; d < 10; d++) {
            String p = "0000" + pos.charAt(d), n = "0000" + neg.charAt(d);
            BigDecimal pv = Zoned.decode(p, 2), nv = Zoned.decode(n, 2);
            assertEquals(BigDecimal.valueOf(d, 2), pv);
            assertEquals(BigDecimal.valueOf(-d, 2), nv);
            assertEquals(p, Zoned.encode(pv, 5, 2));
            // negative zero ("}") re-encodes as "{": COBOL writes "{" for a zero result
            assertEquals(d == 0 ? "0000{" : n, Zoned.encode(nv, 5, 2));
        }
    }

    @Test
    void zeroEncodesAsBrace() {
        assertEquals("00000000000{", Zoned.encode(BigDecimal.ZERO, 12, 2));
        assertEquals("00000000000{", Zoned.encode(new BigDecimal("-0.004"), 12, 2));
    }

    @Test
    void plainDigitCountsAsPositive() {
        assertEquals(new BigDecimal("1.25"), Zoned.decode("00125", 2));
    }

    @Test
    void negativeExampleFromIntent() {
        assertEquals(new BigDecimal("-763.00"), Zoned.decode("00000007630}", 2));
    }
}
