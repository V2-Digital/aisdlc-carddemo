package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class GoldenTest {
    private static void compare(Support.Run r, String scenario, int lines) throws IOException {
        Path g = Support.GOLDEN.resolve(scenario);
        assertEquals(0, r.result().rc());
        assertEquals(Support.read(g.resolve("RC.txt")).trim(), "0");
        assertEquals(Support.read(g.resolve("TRANSACT.txt")), r.file("TRANSACT.txt"));
        assertEquals(Support.read(g.resolve("ACCTFILE.txt")), r.file("ACCTFILE.txt"));
        assertEquals(Support.read(g.resolve("SYSOUT.txt")), r.stdout());
        assertEquals(lines, Support.read(g.resolve("SYSOUT.txt")).split("\n").length);
    }

    @Test
    void stock() throws IOException {
        compare(Support.stock(), "CBACT04C", 152);
    }

    @Test
    void afterCbtrn02c() throws IOException {
        compare(Support.afterCbtrn02c(), "CBACT04C-after-CBTRN02C", 302);
    }
}
