package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** R2: interest is truncated (toward zero), never rounded. */
class InterestTest {
    static final int AMT = 132; // TRAN-AMT offset in the 350-byte record

    private String amount(Path tmp, String bal) throws IOException {
        Path in = Files.createDirectory(tmp.resolve("in"));
        Fixtures.put(in, "TCATBALF", Fixtures.tcat("00000000001", "01", "0001", bal));
        Fixtures.put(in, "ACCTFILE", Fixtures.acct("00000000001", "00000000100{", "0000000000{", "0000000000{", "G1"));
        Fixtures.put(in, "XREFFILE", Fixtures.xref("1234567890123456", "00000000001"));
        Fixtures.put(in, "DISCGRP", Fixtures.disc("G1", "01", "0001", "00150{"));
        Path out = tmp.resolve("out");
        assertEquals(0, Fixtures.run(in, out));
        return Fixtures.lines(out.resolve("TRANSACT.txt")).get(0).substring(AMT, AMT + 11);
    }

    @Test
    void truncatesNotRounds(@TempDir Path tmp) throws IOException {
        // 100.50 * 15.00 / 1200 = 1.25625 -> 1.25 (half-up would give 1.26)
        assertEquals("0000000012E", amount(tmp, "0000001005{"));
    }

    @Test
    void negativeTruncatesTowardZero(@TempDir Path tmp) throws IOException {
        // -100.50 -> -1.25625 -> -1.25 (not -1.26)
        assertEquals("0000000012N", amount(tmp, "0000001005}"));
    }

    @Test
    void goldenCasesWhereHalfUpWouldDiffer() throws IOException {
        List<String> tcat = Fixtures.lines(Fixtures.GOLDEN.resolve("CBTRN02C/TCATBALF.txt"));
        List<String> tx = Fixtures.lines(Fixtures.GOLDEN.resolve("CBACT04C-after-CBTRN02C/TRANSACT.txt"));
        int i = 0;
        int differs = 0;
        for (String t : tcat) {
            if (!t.substring(11, 17).equals("010001")) {
                continue; // type 03 has rate 0: no transaction
            }
            BigDecimal exact = Zoned.decode(t.substring(17, 28), 2).multiply(new BigDecimal("15"))
                    .divide(new BigDecimal(1200), 10, RoundingMode.DOWN);
            BigDecimal trunc = exact.setScale(2, RoundingMode.DOWN);
            assertEquals(trunc, Zoned.decode(tx.get(i++).substring(AMT, AMT + 11), 2));
            if (!trunc.equals(exact.setScale(2, RoundingMode.HALF_UP))) {
                differs++;
            }
        }
        assertEquals(50, i);
        assertTrue(differs > 0, "expected golden cases where half-up differs, got " + differs);
    }
}
