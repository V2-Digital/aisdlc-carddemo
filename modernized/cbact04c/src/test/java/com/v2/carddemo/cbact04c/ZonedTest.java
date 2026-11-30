package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ZonedTest {
    @Test
    void roundTrip() {
        for (String v : new String[] {"0.00", "1.23", "-1.23", "187.00", "-0.01", "9999999.99", "-9999999.99"}) {
            assertEquals(new BigDecimal(v), Zoned.decode(Zoned.encode(new BigDecimal(v), 11, 2), 2));
        }
    }

    @Test
    void overpunchChars() {
        assertEquals("0000000000{", Zoned.encode(BigDecimal.ZERO, 11, 2));
        assertEquals("0000000187G", Zoned.encode(new BigDecimal("18.77"), 11, 2));
        assertEquals("0000000012L", Zoned.encode(new BigDecimal("-1.23"), 11, 2));
        assertEquals("0000000010}", Zoned.encode(new BigDecimal("-1.00"), 11, 2));
    }

    @Test
    void negativeZeroNormalised() {
        assertEquals("0000000000{", Zoned.encode(new BigDecimal("-0.00"), 11, 2));
    }
}
