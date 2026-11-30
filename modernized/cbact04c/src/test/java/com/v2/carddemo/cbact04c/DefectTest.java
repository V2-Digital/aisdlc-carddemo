package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Characterization tests: each pins a legacy defect that is deliberately preserved. */
class DefectTest {
    @TempDir Path tmp;

    private Path two(String bal1, String bal2) throws Exception {
        return Fx.inputs(tmp.resolve("in"),
                List.of(Fx.tcat(Fx.id(1), "01", "0001", bal1), Fx.tcat(Fx.id(2), "01", "0001", bal2)),
                List.of(Fx.xref("4111111111111111", Fx.id(1)), Fx.xref("4222222222222222", Fx.id(2))),
                List.of(Fx.acct(Fx.id(1), "00000000000{", ""), Fx.acct(Fx.id(2), "00000000000{", "")),
                List.of(Fx.disc("DEFAULT", "01", "0001", "00120{")));
    }

    @Test
    void r1_lastAccountIsNeverRewritten() throws Exception {
        Path in = two("0000100000{", "0000100000{");
        assertEquals(0, Fx.run(in, tmp.resolve("out")));
        List<String> out = Fx.lines(tmp.resolve("out/ACCTFILE.txt"));
        assertEquals(Zoned.encode(new java.math.BigDecimal("100.00"), 12, 2),
                out.get(0).substring(12, 24)); // 10000.00 * 12% / 12 = 100.00 added
        assertEquals("00000000000{", out.get(0).substring(78, 90));            // cycle credit zeroed
        assertEquals(Fx.lines(in.resolve("ACCTFILE.txt")).get(1), out.get(1)); // last account untouched
        assertEquals(2, Fx.lines(tmp.resolve("out/TRANSACT.txt")).size());     // yet its interest was written
    }

    @Test
    void r2_blankGroupIdAlwaysFallsBackToDefaultWithTwoNoiseLines() throws Exception {
        assertEquals(0, Fx.run(two("0000100000{", "0000100000{"), tmp.resolve("out")));
        String so = Files.readString(tmp.resolve("out/SYSOUT.txt"));
        assertEquals(2, so.split("DISCLOSURE GROUP RECORD MISSING", -1).length - 1);
        assertEquals(2, so.split("TRY WITH DEFAULT GROUP CODE", -1).length - 1);
    }

    @Test
    void r3_zeroAmountInterestTransactionIsWritten() throws Exception {
        assertEquals(0, Fx.run(two("0000000000{", "0000000000{"), tmp.resolve("out")));
        List<String> t = Fx.lines(tmp.resolve("out/TRANSACT.txt"));
        assertEquals(2, t.size());
        assertEquals("0000000000{", t.get(0).substring(132, 143));
    }

    @Test
    void r4_interestIsTruncatedNotRounded() throws Exception {
        // 0.99 * 12 / 1200 = 0.0099 -> 0.00 (rounding would give 0.01)
        assertEquals(0, Fx.run(two("0000000009I", "0000000000{"),
                tmp.resolve("out")));
        assertEquals("0000000000{", Fx.lines(tmp.resolve("out/TRANSACT.txt")).get(0).substring(132, 143));
    }

    @Test
    void r5_discgrpOpenErrorSaysDalyRejects() throws Exception {
        Path in = two("0000100000{", "0000100000{");
        Files.delete(in.resolve("DISCGRP.txt"));
        assertEquals(16, Fx.run(in, tmp.resolve("out")));
        assertTrue(Files.readString(tmp.resolve("out/SYSOUT.txt")).contains("ERROR OPENING DALY REJECTS FILE"));
    }

    @Test
    void zeroRateWritesNoTransactionAndKeepsCounter() throws Exception {
        Path in = Fx.inputs(tmp.resolve("in"),
                List.of(Fx.tcat(Fx.id(1), "02", "0001", "0000100000{"), Fx.tcat(Fx.id(2), "01", "0001", "0000100000{")),
                List.of(Fx.xref("4111111111111111", Fx.id(1)), Fx.xref("4222222222222222", Fx.id(2))),
                List.of(Fx.acct(Fx.id(1), "00000000000{", "G"), Fx.acct(Fx.id(2), "00000000000{", "G")),
                List.of(Fx.disc("G", "02", "0001", "00000{"), Fx.disc("G", "01", "0001", "00120{")));
        assertEquals(0, Fx.run(in, tmp.resolve("out")));
        List<String> t = Fx.lines(tmp.resolve("out/TRANSACT.txt"));
        assertEquals(1, t.size());
        assertTrue(t.get(0).startsWith("2022071800000001"));
    }

    @Test
    void emptyTcatbalLeavesAccountsUnchanged() throws Exception {
        Path in = Fx.inputs(tmp.resolve("in"), List.of(), List.of(), List.of(Fx.acct(Fx.id(1), "00000000000{", "G")),
                List.of());
        assertEquals(0, Fx.run(in, tmp.resolve("out")));
        assertEquals(Fx.lines(in.resolve("ACCTFILE.txt")), Fx.lines(tmp.resolve("out/ACCTFILE.txt")));
        assertEquals(0, Fx.lines(tmp.resolve("out/TRANSACT.txt")).size());
    }
}
