package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Unit and characterization tests on crafted inputs (acceptance criteria 5-10). */
class BehaviourTest {
    static final String A1 = "00000000001";
    static final String A2 = "00000000002";
    static final String A3 = "00000000003";
    static final String MISSING = "DISCLOSURE GROUP RECORD MISSING\nTRY WITH DEFAULT GROUP CODE\n";

    @TempDir Path tmp;
    String sys;
    int rc;
    Path out;

    static String acct(String id, String group, String bal) {
        return RecordFile.fit(id + "Y" + bal + "00000020200{00000010200{2014-11-202025-05-202025-05-20"
                + "00000000500{00000000700{" + " ".repeat(10) + group, 300);
    }

    static String tcat(String acct, String type, String cat, String bal) {
        return RecordFile.fit(acct + type + cat + bal, 50);
    }

    static String xref(String card, String acct) {
        return RecordFile.fit(card + "000000000" + acct, 50);
    }

    static String disc(String group, String type, String cat, String rate) {
        return RecordFile.fit(RecordFile.fit(group, 10) + type + cat + rate, 50);
    }

    static final List<String> XREFS = List.of(
            xref("1111111111111111", A1), xref("2222222222222222", A2), xref("3333333333333333", A3));
    static final List<String> DEFAULTS = List.of(
            disc("DEFAULT", "01", "0001", "00150{"), disc("DEFAULT", "03", "0001", "00000{"));
    static final List<String> ACCTS = List.of(
            acct(A1, "", "00000001940{"), acct(A2, "", "00000001580{"), acct(A3, "", "00000001470{"));

    void run(List<String> tc, List<String> xr, List<String> dg, List<String> ac) throws Exception {
        Path in = Files.createDirectories(tmp.resolve("in"));
        RecordFile.write(in.resolve("TCATBALF.txt"), tc);
        if (xr != null) RecordFile.write(in.resolve("XREFFILE.txt"), xr);
        if (dg != null) RecordFile.write(in.resolve("DISCGRP.txt"), dg);
        RecordFile.write(in.resolve("ACCTFILE.txt"), ac);
        out = tmp.resolve("out");
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        rc = new Cbact04c(in, out, "2022071800", Clock.fixed(Main.parseClock("2022071800000000"), ZoneOffset.UTC),
                new PrintStream(b, true, "ISO-8859-1"), new PrintStream(new ByteArrayOutputStream())).run();
        sys = b.toString("ISO-8859-1");
    }

    List<String> lines(String f) throws Exception {
        return Files.readAllLines(out.resolve(f), StandardCharsets.ISO_8859_1);
    }

    String amount(String tran) {
        return tran.substring(132, 143);
    }

    /** 1164.87 at 15.00% = 14.560875 is written as 14.56 (D2: truncation, golden account 1). */
    @Test
    void truncates() throws Exception {
        run(List.of(tcat(A1, "01", "0001", "0000011648G"), tcat(A2, "03", "0001", "00000000000{")),
                XREFS, DEFAULTS, ACCTS);
        assertEquals("0000000145F", amount(lines("TRANSACT.txt").get(0)));
        // 194.00 + 14.56 = 208.56 on update; 12-digit field.
        assertEquals("00000002085F", lines("ACCTFILE.txt").get(0).substring(12, 24));
    }

    /** Negative interest truncates toward zero; value taken from the COBOL run (-1000.05 -> -12.50). */
    @Test
    void negativeBalanceTruncatesTowardZero() throws Exception {
        run(List.of(tcat(A1, "01", "0001", "0000010000N"), tcat(A2, "03", "0001", "00000000000{")),
                XREFS, DEFAULTS, ACCTS);
        assertEquals("0000000125}", amount(lines("TRANSACT.txt").get(0)));
        assertEquals("00000001815{", lines("ACCTFILE.txt").get(0).substring(12, 24));
    }

    @Test
    void groupSpecificRateIsUsedWithoutFallback() throws Exception {
        List<String> accts = List.of(acct(A1, "GRP", "00000001940{"), acct(A2, "", "00000001580{"));
        List<String> dg = List.of(disc("GRP", "01", "0001", "00020{"), disc("DEFAULT", "03", "0001", "00000{"));
        run(List.of(tcat(A1, "01", "0001", "0000100000{"), tcat(A2, "03", "0001", "00000000000{")),
                XREFS, dg, accts);
        assertEquals("0000000166F", amount(lines("TRANSACT.txt").get(0)));
        assertFalse(sys.substring(0, sys.indexOf(tcat(A2, "03", "0001", "00000000000{"))).contains("MISSING"));
    }

    @Test
    void missingGroupFallsBackToDefaultAndPrintsTwoLines() throws Exception {
        run(List.of(tcat(A1, "01", "0001", "0000100000{"), tcat(A2, "03", "0001", "00000000000{")),
                XREFS, DEFAULTS, ACCTS);
        assertEquals(0, rc);
        assertEquals(MISSING + tcat(A2, "03", "0001", "00000000000{") + "\n" + MISSING,
                sys.substring(sys.indexOf(MISSING), sys.indexOf("END OF EXECUTION")));
    }

    @Test
    void missingDefaultRateAbends() throws Exception {
        run(List.of(tcat(A1, "02", "0001", "0000100000{")), XREFS, DEFAULTS, ACCTS);
        assertEquals(16, rc);
        assertEquals("START OF EXECUTION OF PROGRAM CBACT04C\n" + tcat(A1, "02", "0001", "0000100000{") + "\n"
                + MISSING + "ERROR READING DEFAULT DISCLOSURE GROUP\nFILE STATUS IS: NNNN0023\nABENDING PROGRAM\n", sys);
    }

    /** Rate 0: no transaction, but the account is still updated (cycle totals reset). */
    @Test
    void zeroRateWritesNoTransactionButAccountIsUpdated() throws Exception {
        run(List.of(tcat(A1, "03", "0001", "0000100000{"), tcat(A2, "03", "0001", "0000100000{")),
                XREFS, DEFAULTS, ACCTS);
        assertEquals(0, lines("TRANSACT.txt").size());
        String a1 = lines("ACCTFILE.txt").get(0);
        assertEquals("00000001940{", a1.substring(12, 24));
        assertEquals("00000000000{00000000000{", a1.substring(78, 102));
    }

    /** D1: the last account in TCATBALF is never rewritten, though its transaction is written. */
    @Test
    void lastAccountDefectLastAccountNotUpdated() throws Exception {
        run(List.of(tcat(A1, "01", "0001", "0000100000{"), tcat(A2, "01", "0001", "0000100000{")),
                XREFS, DEFAULTS, ACCTS);
        assertEquals(2, lines("TRANSACT.txt").size());
        assertEquals(ACCTS.get(1), lines("ACCTFILE.txt").get(1));
        assertEquals(ACCTS.get(2), lines("ACCTFILE.txt").get(2));
        assertFalse(ACCTS.get(0).equals(lines("ACCTFILE.txt").get(0)));
    }

    @Test
    void transactionFormat() throws Exception {
        run(List.of(tcat(A1, "01", "0001", "0000100000{"), tcat(A2, "01", "0001", "0000100000{"),
                tcat(A3, "03", "0001", "0000100000{")), XREFS, DEFAULTS, ACCTS);
        List<String> t = lines("TRANSACT.txt");
        assertEquals(2, t.size());
        String ts = "2022-07-18-00.00.00.000000";
        assertEquals("2022071800000001" + "01" + "0005" + RecordFile.fit("System", 10)
                + RecordFile.fit("Int. for a/c " + A1, 100) + "0000001250{" + "000000000" + " ".repeat(110)
                + "1111111111111111" + ts + ts + " ".repeat(20), t.get(0));
        assertEquals("202207180000" + "0002", t.get(1).substring(0, 16));
        assertEquals(350, t.get(1).length());
        assertEquals("2222222222222222", t.get(1).substring(262, 278));
    }

    @Test
    void accountNotFound() throws Exception {
        run(List.of(tcat(A3, "01", "0001", "0000100000{")), XREFS, DEFAULTS, List.of(ACCTS.get(0)));
        assertEquals(16, rc);
        assertEquals("START OF EXECUTION OF PROGRAM CBACT04C\n" + tcat(A3, "01", "0001", "0000100000{") + "\n"
                + "ACCOUNT NOT FOUND: " + A3 + "\nERROR READING ACCOUNT FILE\nFILE STATUS IS: NNNN0023\nABENDING PROGRAM\n", sys);
    }

    @Test
    void xrefNotFoundKeepsPartialOutput() throws Exception {
        run(List.of(tcat(A1, "01", "0001", "0000100000{"), tcat(A2, "01", "0001", "0000100000{")),
                List.of(XREFS.get(0)), DEFAULTS, ACCTS);
        assertEquals(16, rc);
        assertEquals("ACCOUNT NOT FOUND: " + A2 + "\nERROR READING XREF FILE\nFILE STATUS IS: NNNN0023\nABENDING PROGRAM\n",
                sys.substring(sys.indexOf("ACCOUNT NOT FOUND")));
        assertEquals(1, lines("TRANSACT.txt").size());
    }

    /** F4: the DISCGRP open message says DALY REJECTS. */
    @Test
    void missingDiscgrpFileUsesMisleadingMessage() throws Exception {
        run(List.of(tcat(A1, "01", "0001", "0000100000{")), XREFS, null, ACCTS);
        assertEquals(16, rc);
        assertEquals("START OF EXECUTION OF PROGRAM CBACT04C\nERROR OPENING DALY REJECTS FILE\n"
                + "FILE STATUS IS: NNNN0035\nABENDING PROGRAM\n", sys);
    }

    @Test
    void emptyTcatbalWritesNothing() throws Exception {
        run(List.of(), XREFS, DEFAULTS, ACCTS);
        assertEquals(0, rc);
        assertEquals(0, lines("TRANSACT.txt").size());
        assertEquals(ACCTS, lines("ACCTFILE.txt"));
    }
}
