package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** R1: the last account in TCATBALF is charged but never rewritten. */
class DefectR1Test {
    @Test
    void lastAccountChargedButNotUpdated_R1(@TempDir Path tmp) throws IOException {
        Path in = Files.createDirectory(tmp.resolve("in"));
        Path out = tmp.resolve("out");
        Fixtures.stock(in);
        Path prev = Fixtures.GOLDEN.resolve("CBTRN02C");
        Files.copy(prev.resolve("ACCTFILE.txt"), in.resolve("ACCTFILE.txt"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.copy(prev.resolve("TCATBALF.txt"), in.resolve("TCATBALF.txt"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        assertEquals(0, Fixtures.run(in, out));

        String before = Fixtures.lines(in.resolve("ACCTFILE.txt")).stream()
                .filter(l -> l.startsWith("00000000050")).findFirst().orElseThrow();
        String after = Fixtures.lines(out.resolve("ACCTFILE.txt")).stream()
                .filter(l -> l.startsWith("00000000050")).findFirst().orElseThrow();
        assertEquals(before, after);
        assertTrue(after.startsWith("00000000050Y00000019458G"), "balance stays 1945.87");

        String tx = Fixtures.lines(out.resolve("TRANSACT.txt")).stream()
                .filter(l -> l.startsWith("2022071800000050")).findFirst().orElseThrow();
        assertEquals("0000000187G", tx.substring(InterestTest.AMT, InterestTest.AMT + 11));

        // contrast: the previous account (049) was updated
        String b49 = Fixtures.lines(in.resolve("ACCTFILE.txt")).get(48);
        String a49 = Fixtures.lines(out.resolve("ACCTFILE.txt")).get(48);
        assertTrue(!b49.equals(a49));
    }
}
