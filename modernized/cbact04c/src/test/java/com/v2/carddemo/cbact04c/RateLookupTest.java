package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RateLookupTest {
    private static final String MISS = "DISCLOSURE GROUP RECORD MISSING\nTRY WITH DEFAULT GROUP CODE\n";

    @Test
    void groupMissFallsBackToDefault(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d).std("00000000001", "00000000002").tcat("00000000001", "01", "0001", "1200.00")
                .tcat("00000000002", "01", "0001", "0");
        assertEquals(0, fx.run("2022071800"));
        assertTrue(fx.sysout.contains(MISS));
        assertEquals("0000000150{", Fx.amount(fx.trans.get(0)));
    }

    @Test
    void groupHitUsesGroupRateNoMissLines(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d).std("00000000001", "00000000002").disc("GRP", "01", "0001", "24.00")
                .tcat("00000000001", "01", "0001", "1200.00").tcat("00000000002", "01", "0001", "0");
        fx.acct.set(0, fx.acct.get(0).substring(0, 112) + "GRP       " + fx.acct.get(0).substring(122));
        assertEquals(0, fx.run("2022071800"));
        assertFalse(fx.sysout.substring(0, fx.sysout.indexOf("00000000002")).contains("MISSING"));
        assertEquals("0000000240{", Fx.amount(fx.trans.get(0)));
    }

    @Test
    void missingDefaultAbends(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d).std("00000000001").tcat("00000000001", "02", "0009", "10.00");
        assertEquals(16, fx.run("2022071800"));
        assertTrue(fx.sysout.endsWith(MISS + "ERROR READING DEFAULT DISCLOSURE GROUP\nFILE STATUS IS: NNNN0023\nABENDING PROGRAM\n"),
                fx.sysout);
    }
}
