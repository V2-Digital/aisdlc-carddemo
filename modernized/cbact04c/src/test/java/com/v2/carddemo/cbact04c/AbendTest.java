package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AbendTest {
    @TempDir Path tmp;

    private int run(List<String> xref, List<String> acct, List<String> disc) throws Exception {
        Path in = Fx.inputs(tmp.resolve("in"), List.of(Fx.tcat(Fx.id(1), "01", "0001", "0000010000{")),
                xref, acct, disc);
        return Fx.run(in, tmp.resolve("out"));
    }

    private void assertAbended(String... msgs) throws Exception {
        assertFalse(Files.exists(tmp.resolve("out/TRANSACT.txt")));
        assertFalse(Files.exists(tmp.resolve("out/ACCTFILE.txt")));
        assertEquals("16\n", Files.readString(tmp.resolve("out/RC.txt")));
        String so = Files.readString(tmp.resolve("out/SYSOUT.txt"));
        for (String m : msgs) assertTrue(so.contains(m), m);
        assertTrue(so.endsWith("ABENDING PROGRAM\n"));
    }

    private final List<String> x = List.of(Fx.xref("4111111111111111", Fx.id(1)));
    private final List<String> a = List.of(Fx.acct(Fx.id(1), "00000000000{", "G"));

    @Test
    void missingGroupFallsBackToDefault() throws Exception {
        assertEquals(0, run(x, a, List.of(Fx.disc("DEFAULT", "01", "0001", "00120{"))));
        String so = Files.readString(tmp.resolve("out/SYSOUT.txt"));
        assertTrue(so.contains("DISCLOSURE GROUP RECORD MISSING\nTRY WITH DEFAULT GROUP CODE\n"));
        assertEquals(1, Fx.lines(tmp.resolve("out/TRANSACT.txt")).size());
    }

    @Test
    void missingDefaultAbends() throws Exception {
        assertEquals(16, run(x, a, List.of(Fx.disc("OTHER", "01", "0001", "00120{"))));
        assertAbended("ERROR READING DEFAULT DISCLOSURE GROUP", "FILE STATUS IS: NNNN0023");
    }

    @Test
    void missingAccountAbends() throws Exception {
        assertEquals(16, run(x, List.of(Fx.acct(Fx.id(9), "00000000000{", "G")),
                List.of(Fx.disc("G", "01", "0001", "00120{"))));
        assertAbended("ACCOUNT NOT FOUND: " + Fx.id(1), "ERROR READING ACCOUNT FILE");
    }

    @Test
    void missingXrefAbends() throws Exception {
        assertEquals(16, run(List.of(Fx.xref("4111111111111111", Fx.id(9))), a,
                List.of(Fx.disc("G", "01", "0001", "00120{"))));
        assertAbended("ACCOUNT NOT FOUND: " + Fx.id(1), "ERROR READING XREF FILE");
    }

    @Test
    void missingInputFileAbends() throws Exception {
        Path in = Fx.inputs(tmp.resolve("in"), List.of(), x, a, List.of());
        Files.delete(in.resolve("DISCGRP.txt"));
        assertEquals(16, Fx.run(in, tmp.resolve("out")));
        assertAbended("ERROR OPENING DALY REJECTS FILE");
    }
}
