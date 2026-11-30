package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InterestTest {
    private String amt(Path d, String bal) throws IOException {
        Fx fx = new Fx(d).std("00000000001", "00000000002").tcat("00000000001", "01", "0001", bal)
                .tcat("00000000002", "01", "0001", "0");
        assertEquals(0, fx.run("2022071800"));
        return Fx.amount(fx.trans.get(0));
    }

    /** 0.40 * 15 / 1200 = 0.005: truncation gives 0.00, half-up rounding would give 0.01. */
    @Test
    void truncatesNotRounds_positive(@TempDir Path d) throws IOException {
        assertEquals("0000000000{", amt(d, "0.40"));
    }

    /** 1.00*15/1200 = 0.0125 -> 0.01 ; 99.99*15/1200=1.249875 -> 1.24 (half-up 1.25). */
    @Test
    void truncatesNotRounds_largerCase(@TempDir Path d) throws IOException {
        assertEquals("0000000012D", amt(d, "99.99"));
    }

    /** -99.99 -> -1.249875 -> -1.24 (toward zero), overpunch D -> M. */
    @Test
    void negativeTruncatesTowardZero(@TempDir Path d) throws IOException {
        assertEquals("0000000012M", amt(d, "-99.99"));
    }

    /** Tiny negative interest truncates to -0, written as '{'. */
    @Test
    void negativeZeroWrittenPositive(@TempDir Path d) throws IOException {
        assertEquals("0000000000{", amt(d, "-0.40"));
    }

    @Test
    void multipleCategoriesAccumulate(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d).std("00000000001", "00000000002").disc("DEFAULT", "01", "0002", "12.00")
                .tcat("00000000001", "01", "0001", "1200.00").tcat("00000000001", "01", "0002", "1200.00")
                .tcat("00000000002", "01", "0001", "0");
        assertEquals(0, fx.run("2022071800"));
        assertEquals(3, fx.trans.size()); // acct 2 (balance 0, rate 15) still posts a 0.00 transaction
        // 100.00 + 15.00 + 12.00 added once at the break, in one rewrite
        assertEquals("00000001270{", Fx.bal(fx.accts.get(0)));
    }

    @Test
    void timestampFormatAndLayout(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d).std("00000000001", "00000000002").tcat("00000000001", "01", "0001", "1200.00")
                .tcat("00000000002", "01", "0001", "0");
        fx.run("2022071800", java.time.LocalDateTime.of(2023, 1, 2, 3, 4, 5, 670_000_000));
        String t = fx.trans.get(0);
        assertEquals(350, t.length());
        assertEquals("2022071800000001", t.substring(0, 16));
        assertEquals("2023-01-02-03.04.05.670000", t.substring(t.length() - 20 - 52, t.length() - 20 - 26));
        assertEquals("2023-01-02-03.04.05.670000", t.substring(t.length() - 20 - 26, t.length() - 20));
        assertTrue(t.endsWith(" ".repeat(20)));
    }
}
