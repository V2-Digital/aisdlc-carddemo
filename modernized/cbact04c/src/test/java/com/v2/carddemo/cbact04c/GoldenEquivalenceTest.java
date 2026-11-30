package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GoldenEquivalenceTest {
    static final Path ROOT = Path.of("../..").toAbsolutePath().normalize();
    @TempDir Path tmp;

    private void copy(Path src, Path dir, String dd) throws IOException {
        Files.createDirectories(dir);
        Files.copy(src, dir.resolve(dd + ".txt"), StandardCopyOption.REPLACE_EXISTING);
    }

    private void compare(String scenario, Path out, int lines) throws IOException {
        for (String f : new String[] {"TRANSACT", "ACCTFILE", "SYSOUT", "RC"}) {
            byte[] exp = Files.readAllBytes(ROOT.resolve("legacy/golden/" + scenario + "/" + f + ".txt"));
            assertArrayEquals(exp, Files.readAllBytes(out.resolve(f + ".txt")), scenario + " " + f);
        }
        assertEquals(lines, Files.readAllLines(out.resolve("SYSOUT.txt")).size());
    }

    @Test
    void stock() throws IOException {
        Path a = ROOT.resolve("app/data/ASCII"), in = tmp.resolve("in");
        copy(a.resolve("tcatbal.txt"), in, "TCATBALF");
        copy(a.resolve("cardxref.txt"), in, "XREFFILE");
        copy(a.resolve("acctdata.txt"), in, "ACCTFILE");
        copy(a.resolve("discgrp.txt"), in, "DISCGRP");
        assertEquals(0, Fx.run(in, tmp.resolve("out")));
        compare("CBACT04C", tmp.resolve("out"), 152);
        assertEquals(50, Files.readAllLines(tmp.resolve("out/TRANSACT.txt")).size());
        assertEquals(50, Files.readAllLines(tmp.resolve("out/ACCTFILE.txt")).size());
    }

    @Test
    void afterPosting() throws IOException {
        Path g = ROOT.resolve("legacy/golden/CBTRN02C"), a = ROOT.resolve("app/data/ASCII"), in = tmp.resolve("in");
        copy(g.resolve("TCATBALF.txt"), in, "TCATBALF");
        copy(g.resolve("ACCTFILE.txt"), in, "ACCTFILE");
        copy(a.resolve("cardxref.txt"), in, "XREFFILE");
        copy(a.resolve("discgrp.txt"), in, "DISCGRP");
        assertEquals(0, Fx.run(in, tmp.resolve("out")));
        compare("CBACT04C-after-CBTRN02C", tmp.resolve("out"), 302);
        // R1: account 50 (last) is not rewritten, so it equals the CBTRN02C output
        var before = Files.readAllLines(g.resolve("ACCTFILE.txt"));
        var after = Files.readAllLines(tmp.resolve("out/ACCTFILE.txt"));
        assertEquals(50, after.size());
        assertEquals(before.get(49), after.get(49));
        assertTrue(after.get(49).startsWith("00000000050"));
        long changed = 0;
        for (int i = 0; i < 50; i++) if (!before.get(i).equals(after.get(i))) changed++;
        assertEquals(49, changed);
    }
}
