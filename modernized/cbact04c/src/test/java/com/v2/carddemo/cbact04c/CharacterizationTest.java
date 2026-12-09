package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Pins preserved legacy behaviour on small synthetic inputs. */
class CharacterizationTest {
    private static final String Z = "00000000000{";
    private static final String CARD1 = "1111111111111111";
    private static final String CARD2 = "2222222222222222";
    private static final String CARD3 = "3333333333333333";

    private Path in(Path tmp, String tcat, String accts, String xref, String disc) throws IOException {
        Path in = Files.createDirectory(tmp.resolve("in"));
        Fixtures.put(in, "TCATBALF", tcat);
        Fixtures.put(in, "ACCTFILE", accts);
        Fixtures.put(in, "XREFFILE", xref);
        Fixtures.put(in, "DISCGRP", disc);
        return in;
    }

    @Test
    void groupHitIsUsedBeforeDefault(@TempDir Path tmp) throws IOException {
        Path in = in(tmp, Fixtures.tcat("00000000001", "01", "0001", "0000010000{"),
                Fixtures.acct("00000000001", "00000000100{", Z, Z, "G1"),
                Fixtures.xref(CARD1, "00000000001"),
                Fixtures.disc("G1", "01", "0001", "01200{") + Fixtures.disc("DEFAULT", "01", "0001", "00150{"));
        Path out = tmp.resolve("out");
        assertEquals(0, Fixtures.run(in, out));
        assertEquals("0000001000{", tx(out, 0).substring(InterestTest.AMT, InterestTest.AMT + 11)); // 100.00 * 12% / 12 = 10.00
        assertTrue(!Fixtures.sysout(out).contains("DISCLOSURE GROUP RECORD MISSING"));
    }

    @Test
    void missingGroupFallsBackToDefault(@TempDir Path tmp) throws IOException {
        Path in = in(tmp, Fixtures.tcat("00000000001", "01", "0001", "0000010000{"),
                Fixtures.acct("00000000001", "00000000100{", Z, Z, "G1"),
                Fixtures.xref(CARD1, "00000000001"),
                Fixtures.disc("DEFAULT", "01", "0001", "00150{"));
        Path out = tmp.resolve("out");
        assertEquals(0, Fixtures.run(in, out));
        assertEquals("0000000125{", tx(out, 0).substring(InterestTest.AMT, InterestTest.AMT + 11)); // 100.00*15%/12
        String s = Fixtures.sysout(out);
        assertTrue(s.contains("DISCLOSURE GROUP RECORD MISSING\nTRY WITH DEFAULT GROUP CODE\n"));
    }

    @Test
    void zeroRateWritesNoTransactionButAccountIsRewritten(@TempDir Path tmp) throws IOException {
        // acct 1: rate 0 (type 03); acct 2 follows so acct 1 gets its 1050 update; acct 2 is last (R1)
        Path in = in(tmp,
                Fixtures.tcat("00000000001", "03", "0001", "0000010000{")
                        + Fixtures.tcat("00000000002", "01", "0001", "0000010000{"),
                Fixtures.acct("00000000001", "00000000100{", "00000000500{", "00000000700}", "")
                        + Fixtures.acct("00000000002", "00000000100{", "00000000500{", "00000000700}", ""),
                Fixtures.xref(CARD1, "00000000001") + Fixtures.xref(CARD2, "00000000002"),
                Fixtures.disc("DEFAULT", "03", "0001", "00000{")
                        + Fixtures.disc("DEFAULT", "01", "0001", "00150{"));
        Path out = tmp.resolve("out");
        assertEquals(0, Fixtures.run(in, out));
        List<String> tx = Fixtures.lines(out.resolve("TRANSACT.txt"));
        assertEquals(1, tx.size());
        assertTrue(tx.get(0).contains("Int. for a/c 00000000002"));
        // counter did not advance for the skipped record
        assertTrue(tx.get(0).startsWith("2022071800000001"));
        List<String> acc = Fixtures.lines(out.resolve("ACCTFILE.txt"));
        assertEquals(Z, acc.get(0).substring(78, 90));
        assertEquals(Z, acc.get(0).substring(90, 102));
        assertEquals("00000000100{", acc.get(0).substring(12, 24)); // balance + 0 interest
        // last account untouched (R1)
        assertEquals(Fixtures.lines(in.resolve("ACCTFILE.txt")).get(1), acc.get(1));
    }

    @Test
    void suffixRunsAcrossAccountsAndPaddingIsSpaces(@TempDir Path tmp) throws IOException {
        Path in = in(tmp,
                Fixtures.tcat("00000000001", "01", "0001", "0000010000{")
                        + Fixtures.tcat("00000000001", "01", "0002", "0000010000{")
                        + Fixtures.tcat("00000000002", "01", "0001", "0000010000{"),
                Fixtures.acct("00000000001", "00000000100{", Z, Z, "")
                        + Fixtures.acct("00000000002", "00000000100{", Z, Z, ""),
                Fixtures.xref(CARD1, "00000000001") + Fixtures.xref(CARD2, "00000000002"),
                Fixtures.disc("DEFAULT", "01", "0001", "00150{") + Fixtures.disc("DEFAULT", "01", "0002", "00150{"));
        Path out = tmp.resolve("out");
        assertEquals(0, Fixtures.run(in, out));
        assertEquals("2022071800000001", tx(out, 0).substring(0, 16));
        assertEquals("2022071800000002", tx(out, 1).substring(0, 16));
        assertEquals("2022071800000003", tx(out, 2).substring(0, 16));
        assertEquals(CARD1, tx(out, 1).substring(262, 278));
        assertEquals(CARD2, tx(out, 2).substring(262, 278));
        String t = tx(out, 0);
        assertEquals(350, t.length());
        assertEquals("Int. for a/c 00000000001" + " ".repeat(100 - 24), t.substring(32, 132));
        assertEquals(" ".repeat(110), t.substring(152, 262));
        assertEquals(" ".repeat(20), t.substring(330));
        assertEquals("2022-07-18-00.00.00.000000", t.substring(278, 304));
    }

    @Test
    void firstCardInFileOrderWins_R6(@TempDir Path tmp) throws IOException {
        Path in = in(tmp, Fixtures.tcat("00000000001", "01", "0001", "0000010000{"),
                Fixtures.acct("00000000001", "00000000100{", Z, Z, ""),
                Fixtures.xref(CARD3, "00000000001") + Fixtures.xref(CARD1, "00000000001"),
                Fixtures.disc("DEFAULT", "01", "0001", "00150{"));
        Path out = tmp.resolve("out");
        assertEquals(0, Fixtures.run(in, out));
        assertEquals(CARD3, tx(out, 0).substring(262, 278));
    }

    @Test
    void discgrpOpenMessageSaysDalyRejects_R5(@TempDir Path tmp) throws IOException {
        Path in = in(tmp, "", "", "", "");
        Files.delete(in.resolve("DISCGRP.txt"));
        Path out = tmp.resolve("out");
        assertEquals(16, Fixtures.run(in, out));
        assertTrue(Fixtures.sysout(out).contains("ERROR OPENING DALY REJECTS FILE"));
    }

    @Test
    void balanceOverflowDropsHighOrderDigits_R5(@TempDir Path tmp) throws IOException {
        // balance 9999999999.99 + 12.50 -> 10000000012.49 -> 12.49 (S9(10)V99)
        Path in = in(tmp, Fixtures.tcat("00000000001", "01", "0001", "0000010000{")
                        + Fixtures.tcat("00000000002", "01", "0001", "0000000000{"),
                Fixtures.acct("00000000001", "99999999999I", Z, Z, "")
                        + Fixtures.acct("00000000002", Z, Z, Z, ""),
                Fixtures.xref(CARD1, "00000000001") + Fixtures.xref(CARD2, "00000000002"),
                Fixtures.disc("DEFAULT", "01", "0001", "00150{"));
        Path out = tmp.resolve("out");
        assertEquals(0, Fixtures.run(in, out));
        assertEquals("00000000124I", Fixtures.lines(out.resolve("ACCTFILE.txt")).get(0).substring(12, 24));
    }

    private String tx(Path out, int i) throws IOException {
        return Fixtures.lines(out.resolve("TRANSACT.txt")).get(i);
    }
}
