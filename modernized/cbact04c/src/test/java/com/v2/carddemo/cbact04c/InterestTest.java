package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InterestTest {
    @TempDir Path tmp;

    /** Account 1 has one TCATBAL row; account 2 (rate 0) follows so account 1 is rewritten. */
    private void runOne(String bal, String rate, String acctBal) throws Exception {
        Path in = Fx.inputs(tmp.resolve("in"),
                List.of(Fx.tcat(Fx.id(1), "01", "0001", bal), Fx.tcat(Fx.id(2), "02", "0001", "00000000000{")),
                List.of(Fx.xref("4111111111111111", Fx.id(1)), Fx.xref("4222222222222222", Fx.id(2))),
                List.of(Fx.acct(Fx.id(1), acctBal, "G"), Fx.acct(Fx.id(2), "00000000000{", "G")),
                List.of(Fx.disc("G", "01", "0001", rate), Fx.disc("G", "02", "0001", "00000{")));
        assertEquals(0, Fx.run(in, tmp.resolve("out")));
    }

    private String amount() throws Exception {
        List<String> t = Fx.lines(tmp.resolve("out/TRANSACT.txt"));
        assertEquals(1, t.size());
        return t.get(0).substring(132, 143);
    }

    private String acct1Balance() throws Exception {
        return Fx.lines(tmp.resolve("out/ACCTFILE.txt")).get(0).substring(12, 24);
    }

    @Test
    void account2TruncatesNotRounds() throws Exception {
        // 2339.97 * 15 / 1200 = 29.2496... -> 29.24
        runOne("0000023399G", "00150{", "00000000000{");
        assertEquals("0000000292D", amount());
    }

    @Test
    void negativeBalanceTruncatesTowardZero() throws Exception {
        // -763.00 * 15 / 1200 = -9.5375 -> -9.53
        runOne("0000007630}", "00150{", "00000000000{");
        assertEquals("0000000095L", amount());
        assertEquals(Zoned.encode(new BigDecimal("-9.53"), 12, 2), acct1Balance());
    }

    @Test
    void tinyNegativeTruncatesToZeroWrittenAsBrace() throws Exception {
        // -0.01 * 15 / 1200 = -0.000125 -> 0, written as "{" not "}"
        runOne("0000000000J", "00150{", "00000000000{");
        assertEquals("0000000000{", amount());
    }

    @Test
    void monthlyOverflowDropsHighOrderDigitsModulo1e9() throws Exception {
        // 999999999.99 * 9999.99 / 1200 = 8,333,324,999.xx -> only 9 integer digits survive
        runOne("9999999999I", "99999I", "00000000000{");
        BigDecimal full = Fx.bd("999999999.99").multiply(Fx.bd("9999.99")).divide(Fx.bd("1200"), 2, RoundingMode.DOWN);
        BigDecimal kept = full.remainder(Fx.bd("1000000000"));
        assertTrue(full.compareTo(Fx.bd("1000000000")) > 0);
        assertEquals(Zoned.encode(kept, 11, 2), amount());
    }

    @Test
    void accountBalanceOverflowModulo1e10() throws Exception {
        // 9999999999.90 + 100.00 = 10000000099.90 -> 99.90
        runOne("0000100000{", "00120{", "99999999999{");
        assertEquals("00000000999{", acct1Balance());
    }
}
