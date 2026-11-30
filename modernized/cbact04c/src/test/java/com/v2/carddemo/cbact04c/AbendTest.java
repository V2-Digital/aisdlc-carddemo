package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AbendTest {
    @Test
    void missingAccountAbends(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d).std("00000000001").tcat("00000000009", "01", "0001", "10.00");
        assertEquals(16, fx.run("2022071800"));
        assertTrue(fx.sysout.endsWith("ACCOUNT NOT FOUND: 00000000009\nERROR READING ACCOUNT FILE\nFILE STATUS IS: NNNN0023\nABENDING PROGRAM\n"), fx.sysout);
    }

    @Test
    void missingXrefAbends(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d).std("00000000001").acct("00000000009", "1.00", "").tcat("00000000009", "01", "0001", "10.00");
        assertEquals(16, fx.run("2022071800"));
        assertTrue(fx.sysout.contains("ERROR READING XREF FILE\nFILE STATUS IS: NNNN0023\nABENDING PROGRAM\n"), fx.sysout);
    }

    @Test
    void missingInputFileAbends(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d);
        int rc = fx.exec(d.resolve("nope"), d.resolve("nope"), d.resolve("nope"), d.resolve("nope"),
                d.resolve("a"), d.resolve("t"), "2022071800", Fx.T);
        assertEquals(16, rc);
        assertTrue(fx.sysout.contains("ABENDING PROGRAM"));
    }
}
