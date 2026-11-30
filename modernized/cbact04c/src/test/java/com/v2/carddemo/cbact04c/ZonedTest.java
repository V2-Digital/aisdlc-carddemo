package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ZonedTest {
    @Test
    void allOverpunchDigitsRoundTrip() {
        String pos = "{ABCDEFGHI";
        String neg = "}JKLMNOPQR";
        for (int d = 0; d < 10; d++) {
            assertEquals(new BigDecimal("0.0" + d), Zoned.decode("0000" + pos.charAt(d), 2));
            assertEquals("0000" + pos.charAt(d), Zoned.encode(new BigDecimal("0.0" + d), 5, 2));
            if (d > 0) {
                assertEquals(new BigDecimal("-0.0" + d), Zoned.decode("0000" + neg.charAt(d), 2));
                assertEquals("0000" + neg.charAt(d), Zoned.encode(new BigDecimal("-0.0" + d), 5, 2));
            }
        }
    }

    @Test
    void plusZeroIsBrace() {
        assertEquals("00000000000{", Zoned.encode(BigDecimal.ZERO, 12, 2));
    }

    /** Matches COBOL (see legacy/tests/cbact04c_characterization.sh): a truncated-to-zero negative is written as +0. */
    @Test
    void negativeZeroIsWrittenPositive() {
        assertEquals("0000000000{", Zoned.encode(new BigDecimal("-0.004"), 11, 2));
    }

    @Test
    void overflowDropsHighOrderDigits() {
        assertEquals(new BigDecimal("1.50"), Zoned.wrap(new BigDecimal("1000000001.50"), 11, 2));
        assertEquals("0000000015{", Zoned.encode(new BigDecimal("1000000001.50"), 11, 2));
    }
}
