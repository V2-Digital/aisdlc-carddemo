package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GoldenEquivalenceTest {
    static final Path ROOT = Path.of("../..");
    static final Path ASCII = ROOT.resolve("app/data/ASCII");

    @TempDir Path tmp;

    private void check(String scenario, Path acctSrc, Path tcatSrc, int records) throws Exception {
        Path in = Files.createDirectories(tmp.resolve("in"));
        Files.copy(tcatSrc, in.resolve("TCATBALF.txt"));
        Files.copy(ASCII.resolve("cardxref.txt"), in.resolve("XREFFILE.txt"));
        Files.copy(ASCII.resolve("discgrp.txt"), in.resolve("DISCGRP.txt"));
        Files.copy(acctSrc, in.resolve("ACCTFILE.txt"));
        Path out = tmp.resolve("out");
        ByteArrayOutputStream sys = new ByteArrayOutputStream();
        int rc = new Cbact04c(in, out, "2022071800",
                Clock.fixed(Main.parseClock("2022071800000000"), java.time.ZoneOffset.UTC),
                new PrintStream(sys, true, "ISO-8859-1"), new PrintStream(new ByteArrayOutputStream())).run();
        Path g = ROOT.resolve("legacy/golden/" + scenario);
        assertEquals(Files.readString(g.resolve("RC.txt")).trim(), String.valueOf(rc));
        assertArrayEquals(Files.readAllBytes(g.resolve("TRANSACT.txt")), Files.readAllBytes(out.resolve("TRANSACT.txt")));
        assertArrayEquals(Files.readAllBytes(g.resolve("ACCTFILE.txt")), Files.readAllBytes(out.resolve("ACCTFILE.txt")));
        assertArrayEquals(Files.readAllBytes(g.resolve("SYSOUT.txt")), sys.toByteArray());
        assertEquals(records, Files.readAllLines(out.resolve("TRANSACT.txt")).size());
        assertEquals(50, Files.readAllLines(out.resolve("ACCTFILE.txt")).size());
    }

    @Test
    void stock() throws Exception {
        check("CBACT04C", ASCII.resolve("acctdata.txt"), ASCII.resolve("tcatbal.txt"), 50);
    }

    @Test
    void afterCbtrn02c() throws Exception {
        Path g = ROOT.resolve("legacy/golden/CBTRN02C");
        check("CBACT04C-after-CBTRN02C", g.resolve("ACCTFILE.txt"), g.resolve("TCATBALF.txt"), 50);
    }
}
