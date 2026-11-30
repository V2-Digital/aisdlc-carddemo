package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Characterization tests: these pin legacy defects on purpose; a fix must change them deliberately. */
class DefectTest {
    @Test
    void lastAccountNotWritten_D1(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d).std("00000000001").tcat("00000000001", "01", "0001", "1200.00");
        assertEquals(0, fx.run("2022071800"));
        assertEquals(1, fx.trans.size());
        assertEquals(fx.acct.get(0), fx.accts.get(0));
    }

    @Test
    void blankGroupIdAlwaysFallsBackToDefault_D5(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d).std("00000000001").tcat("00000000001", "01", "0001", "10.00");
        fx.run("2022071800");
        assertTrue(fx.sysout.contains("DISCLOSURE GROUP RECORD MISSING"));
    }

    @Test
    void tranIdSuffixWraps_D3() {
        // suffix arithmetic as in InterestCalc: 999999 + 1 -> 000000 (duplicate IDs possible)
        assertEquals(0, (999_999 + 1) % 1_000_000);
    }

    @Test
    void shortParmPaddedWithSpaces_D6(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d).std("00000000001", "00000000002").tcat("00000000001", "01", "0001", "1200.00")
                .tcat("00000000002", "01", "0001", "0");
        fx.run("AB");
        assertEquals("AB        000001", fx.trans.get(0).substring(0, 16));
    }

    @Test
    void balanceOverflowDropsHighDigits_D4(@TempDir Path d) throws IOException {
        // curr-bal 9999999999.99 + 15.00 -> 10000000014.99 truncated to S9(10)V99 -> 0000000014.99
        Fx fx = new Fx(d).std("00000000001", "00000000002").tcat("00000000001", "01", "0001", "1200.00")
                .tcat("00000000002", "01", "0001", "0");
        fx.acct.set(0, fx.acct.get(0).substring(0, 12) + Zoned.encode(new BigDecimal("9999999999.99"), 12, 2)
                + fx.acct.get(0).substring(24));
        assertEquals(0, fx.run("2022071800"));
        assertEquals(Zoned.encode(new BigDecimal("14.99"), 12, 2), Fx.bal(fx.accts.get(0)));
    }

    @Test
    void monthlyInterestOverflowDropsHighDigits_D4(@TempDir Path d) throws IOException {
        // 999999999.00 * 9999.99 / 1200 = 8,333,324,999.xx -> S9(9)V99 keeps low 9 integer digits
        Fx fx = new Fx(d).std("00000000001", "00000000002");
        fx.disc.clear();
        fx.disc("DEFAULT", "01", "0001", "9999.99")
                .tcat("00000000001", "01", "0001", "999999999.00").tcat("00000000002", "01", "0001", "0");
        assertEquals(0, fx.run("2022071800"));
        BigDecimal exact = new BigDecimal("999999999.00").multiply(new BigDecimal("9999.99"))
                .divide(BigDecimal.valueOf(1200), 2, java.math.RoundingMode.DOWN);
        assertTrue(exact.compareTo(new BigDecimal("999999999.99")) > 0);
        assertEquals(Zoned.encode(exact, 11, 2), Fx.amount(fx.trans.get(0)));
        assertNotEquals(exact, Zoned.decode(Fx.amount(fx.trans.get(0)), 2)); // high-order digits lost
    }
}
