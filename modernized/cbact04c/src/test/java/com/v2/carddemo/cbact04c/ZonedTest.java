package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ZonedTest {
    @Test
    void roundTripsSigns() {
        for (String s : new String[] {"0000000000{", "0000000187G", "00000019458G", "0000000050}", "0000000123R"}) {
            assertEquals(s, Zoned.encode(Zoned.decode(s, 2), s.length(), 2));
        }
        assertEquals(new BigDecimal("18.77"), Zoned.decode("0000000187G", 2));
        assertEquals(new BigDecimal("-12.39"), Zoned.decode("0000000123R", 2));
    }

    @Test
    void highOrderTruncation_R5() {
        assertEquals(new BigDecimal("0.01"), Zoned.fit(new BigDecimal("1000000000.01"), 11, 2));
    }
}
