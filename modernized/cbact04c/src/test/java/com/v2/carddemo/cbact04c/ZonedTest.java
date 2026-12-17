package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ZonedTest {
    @Test
    void roundTripsAllTwentySignChars() {
        String pos = "{ABCDEFGHI";
        String neg = "}JKLMNOPQR";
        for (int d = 0; d < 10; d++) {
            BigDecimal p = Zoned.decode("0000000012" + pos.charAt(d), 2);
            assertEquals(new BigDecimal("12" + d).movePointLeft(2).compareTo(p), 0);
            assertEquals("0000000012" + pos.charAt(d), Zoned.encode(p, 9, 2));
            BigDecimal n = Zoned.decode("0000000012" + neg.charAt(d), 2);
            assertEquals(new BigDecimal("-12" + d).movePointLeft(2).compareTo(n), 0);
            if (d > 0) {
                assertEquals("0000000012" + neg.charAt(d), Zoned.encode(n, 9, 2));
            }
        }
    }

    @Test
    void negativeZeroDecodesToZeroAndIsWrittenPositive() {
        assertEquals(0, Zoned.decode("0000000000}", 2).signum());
        assertEquals("00000000000{", Zoned.encode(Zoned.decode("00000000000}", 2), 10, 2));
    }

    @Test
    void highOrderDigitsAreTruncatedSilently() {
        // 1000000000.10 has 10 integer digits; S9(9)V99 keeps the low 9 -> 0.10
        assertEquals("0000000001{", Zoned.encode(new BigDecimal("1000000000.10"), 9, 2));
    }
}
