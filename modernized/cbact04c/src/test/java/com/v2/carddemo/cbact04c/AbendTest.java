package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AbendTest {
    private Path in(Path tmp, String accts, String xref, String disc) throws IOException {
        Path in = Files.createDirectory(tmp.resolve("in"));
        Fixtures.put(in, "TCATBALF", Fixtures.tcat("00000000001", "01", "0001", "0000010000{"));
        Fixtures.put(in, "ACCTFILE", accts);
        Fixtures.put(in, "XREFFILE", xref);
        Fixtures.put(in, "DISCGRP", disc);
        return in;
    }

    private String run(Path in, Path tmp) throws IOException {
        Path out = tmp.resolve("out");
        assertEquals(16, Fixtures.run(in, out));
        String s = Fixtures.sysout(out);
        assertTrue(s.endsWith("ABENDING PROGRAM\n"), s);
        return s;
    }

    private static final String ACCT = Fixtures.acct("00000000001", "00000000100{", "0000000000{", "0000000000{", "");
    private static final String XREF = Fixtures.xref("1111111111111111", "00000000001");
    private static final String DISC = Fixtures.disc("DEFAULT", "01", "0001", "00150{");

    @Test
    void missingAccount(@TempDir Path tmp) throws IOException {
        String s = run(in(tmp, Fixtures.acct("00000000009", "00000000100{", "0000000000{", "0000000000{", ""), XREF, DISC), tmp);
        assertTrue(s.contains("ACCOUNT NOT FOUND: 00000000001\nERROR READING ACCOUNT FILE\nFILE STATUS IS: NNNN0023\n"));
    }

    @Test
    void missingXref(@TempDir Path tmp) throws IOException {
        String s = run(in(tmp, ACCT, Fixtures.xref("1111111111111111", "00000000009"), DISC), tmp);
        assertTrue(s.contains("ERROR READING XREF FILE\nFILE STATUS IS: NNNN0023\n"));
    }

    @Test
    void missingDefaultRate(@TempDir Path tmp) throws IOException {
        String s = run(in(tmp, ACCT, XREF, Fixtures.disc("DEFAULT", "02", "0001", "00150{")), tmp);
        assertTrue(s.contains("DISCLOSURE GROUP RECORD MISSING\nTRY WITH DEFAULT GROUP CODE\n"
                + "ERROR READING DEFAULT DISCLOSURE GROUP\nFILE STATUS IS: NNNN0023\n"));
    }
}
