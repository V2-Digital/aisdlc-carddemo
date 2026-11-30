package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GoldenEquivalenceTest {
    static final Path ASCII = Fx.ROOT.resolve("app/data/ASCII");
    static final Path GOLD = Fx.ROOT.resolve("legacy/golden");

    private void check(Path dir, Path acctIn, Path tcatIn, String scenario, int sysoutLines) throws IOException {
        Fx fx = new Fx(dir);
        int rc = fx.exec(tcatIn, ASCII.resolve("cardxref.txt"), ASCII.resolve("discgrp.txt"), acctIn,
                dir.resolve("ACCTFILE.txt"), dir.resolve("TRANSACT.txt"), "2022071800", Fx.T);
        Path g = GOLD.resolve(scenario);
        assertEquals(Files.readString(g.resolve("RC.txt")).trim(), String.valueOf(rc));
        assertEquals(0, rc);
        assertArrayEquals(Files.readAllBytes(g.resolve("TRANSACT.txt")), Files.readAllBytes(dir.resolve("TRANSACT.txt")));
        assertArrayEquals(Files.readAllBytes(g.resolve("ACCTFILE.txt")), Files.readAllBytes(dir.resolve("ACCTFILE.txt")));
        assertEquals(Files.readString(g.resolve("SYSOUT.txt"), StandardCharsets.ISO_8859_1), fx.sysout);
        assertEquals(sysoutLines, fx.sysout.split("\n", -1).length - 1);
    }

    @Test
    void stock(@TempDir Path d) throws IOException {
        check(d, ASCII.resolve("acctdata.txt"), ASCII.resolve("tcatbal.txt"), "CBACT04C", 152);
    }

    @Test
    void afterPosting(@TempDir Path d) throws IOException {
        check(d, GOLD.resolve("CBTRN02C/ACCTFILE.txt"), GOLD.resolve("CBTRN02C/TCATBALF.txt"),
                "CBACT04C-after-CBTRN02C", 302);
    }

    /** D1: account 50 is not written back although its transaction (18.77) is posted. */
    @Test
    void lastAccountNotWrittenBack_D1(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d);
        Path in = GOLD.resolve("CBTRN02C");
        fx.exec(in.resolve("TCATBALF.txt"), ASCII.resolve("cardxref.txt"), ASCII.resolve("discgrp.txt"),
                in.resolve("ACCTFILE.txt"), d.resolve("A"), d.resolve("T"), "2022071800", Fx.T);
        String a50 = fx.accts.stream().filter(r -> r.startsWith("00000000050")).findFirst().orElseThrow();
        assertEquals("00000019458G", Fx.bal(a50));
        String t50 = fx.trans.stream().filter(r -> r.startsWith("2022071800000050")).findFirst().orElseThrow();
        assertEquals("0000000187G", Fx.amount(t50));
        assertEquals(50, fx.trans.size());
        long changed = 0;
        var before = Datasets.read(in.resolve("ACCTFILE.txt"), 300);
        for (int i = 0; i < before.size(); i++) if (!before.get(i).equals(fx.accts.get(i))) changed++;
        assertEquals(49, changed);
    }
}
