package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GoldenEquivalenceTest {
    @Test
    void stock(@TempDir Path tmp) throws IOException {
        Path in = Files.createDirectory(tmp.resolve("in"));
        Path out = tmp.resolve("out");
        Fixtures.stock(in);
        int rc = Fixtures.run(in, out);
        Path g = Fixtures.GOLDEN.resolve("CBACT04C");
        Fixtures.assertSame(g, out, "TRANSACT.txt", "ACCTFILE.txt", "SYSOUT.txt");
        assertEquals(Fixtures.read(g.resolve("RC.txt")).trim(), String.valueOf(rc));
        assertEquals(50, Fixtures.lines(out.resolve("TRANSACT.txt")).size());
        assertEquals(50, Fixtures.lines(out.resolve("ACCTFILE.txt")).size());
        assertEquals(152, Fixtures.lines(out.resolve("SYSOUT.txt")).size());
    }

    @Test
    void afterCbtrn02c(@TempDir Path tmp) throws IOException {
        Path in = Files.createDirectory(tmp.resolve("in"));
        Path out = tmp.resolve("out");
        Fixtures.stock(in);
        Path prev = Fixtures.GOLDEN.resolve("CBTRN02C");
        Files.copy(prev.resolve("ACCTFILE.txt"), in.resolve("ACCTFILE.txt"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.copy(prev.resolve("TCATBALF.txt"), in.resolve("TCATBALF.txt"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        int rc = Fixtures.run(in, out);
        Path g = Fixtures.GOLDEN.resolve("CBACT04C-after-CBTRN02C");
        Fixtures.assertSame(g, out, "TRANSACT.txt", "ACCTFILE.txt", "SYSOUT.txt");
        assertEquals(Fixtures.read(g.resolve("RC.txt")).trim(), String.valueOf(rc));
        assertEquals(50, Fixtures.lines(out.resolve("TRANSACT.txt")).size());
        assertEquals(302, Fixtures.lines(out.resolve("SYSOUT.txt")).size());
    }
}
