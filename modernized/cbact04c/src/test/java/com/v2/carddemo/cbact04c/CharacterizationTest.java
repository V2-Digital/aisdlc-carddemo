package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pins preserved legacy behaviour (see spec "Preserved defects"). */
class CharacterizationTest {
    private static String[] lines(String s) { return s.split("\n"); }

    @Test
    void d2_truncatesNotRounds() throws IOException {
        Support.Run r = Support.afterCbtrn02c();
        String[] t = lines(r.file("TRANSACT.txt"));
        String[] cat = lines(Support.read(Support.GOLDEN.resolve("CBTRN02C/TCATBALF.txt")));
        int differ = 0;
        for (String c : cat) {
            if (!c.startsWith("", 0) || !c.substring(11, 17).equals("010001")) continue;
            BigDecimal bal = Zoned.decode(c.substring(17, 28), 2);
            BigDecimal exact = bal.multiply(new BigDecimal("15")).divide(BigDecimal.valueOf(1200), 10, RoundingMode.DOWN);
            BigDecimal trunc = exact.setScale(2, RoundingMode.DOWN);
            BigDecimal round = exact.setScale(2, RoundingMode.HALF_UP);
            String acct = c.substring(0, 11);
            for (String tr : t) {
                if (tr.substring(32, 132).contains("a/c " + acct)) {
                    BigDecimal amt = Zoned.decode(tr.substring(132, 143), 2);
                    assertEquals(0, trunc.compareTo(amt), acct);
                    if (trunc.compareTo(round) != 0) differ++;
                }
            }
        }
        assertEquals(28, differ, "golden amounts where truncation != rounding");
    }

    @Test
    void d1_lastAccountNotRewritten_butItsInterestIsCharged() throws IOException {
        Support.Run r = Support.afterCbtrn02c();
        String[] in = lines(Support.read(Support.GOLDEN.resolve("CBTRN02C/ACCTFILE.txt")));
        String[] out = lines(r.file("ACCTFILE.txt"));
        assertEquals(in[49], out[49]);
        assertTrue(out[49].startsWith("00000000050"));
        String[] t = lines(r.file("TRANSACT.txt"));
        assertTrue(t[49].startsWith("2022071800000050"));
        assertEquals(new BigDecimal("18.77"), Zoned.decode(t[49].substring(132, 143), 2));
        int changed = 0;
        for (int i = 0; i < 50; i++) if (!in[i].equals(out[i])) changed++;
        assertEquals(49, changed);
    }

    @Test
    void d3_stockDataAlwaysFallsBackToDefault() throws IOException {
        Support.Run r = Support.stock();
        long missing = r.result().sysout().stream().filter("DISCLOSURE GROUP RECORD MISSING"::equals).count();
        assertEquals(50, missing);
    }

    @Test
    void zeroRateWritesNoTransaction() throws IOException {
        // type 02 has DEFAULT rate 0
        Support.Run r = Support.synthetic(
                List.of("00000000001020001" + "00000010000{"),
                List.of(Support.xref("4111111111111111", "00000000001")),
                List.of(Support.acct("00000000001", "00000001000{")),
                List.of(Support.disc("DEFAULT", "02", "0001", "00000{")));
        assertEquals(0, r.result().rc());
        assertEquals("", r.file("TRANSACT.txt"));
    }

    @Test
    void groupHitUsesAccountGroupRate() throws IOException {
        String acct = Support.acct("00000000001", "00000001000{");
        acct = Support.pad(acct.substring(0, 112) + "GRP1", 300);
        Support.Run r = Support.synthetic(
                List.of("00000000001010001" + "00000010000{"),
                List.of(Support.xref("4111111111111111", "00000000001")),
                List.of(acct),
                List.of(Support.disc("GRP1", "01", "0001", "00020{"), Support.disc("DEFAULT", "01", "0001", "00015{")));
        assertEquals(0, r.result().rc());
        assertTrue(r.result().sysout().stream().noneMatch(s -> s.contains("MISSING")));
        // 100.00 * 2.00 / 1200 = 0.1666 -> 0.16 (truncated)
        assertEquals(new BigDecimal("0.16"), Zoned.decode(r.file("TRANSACT.txt").split("\n")[0].substring(132, 143), 2));
    }
}
