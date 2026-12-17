package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;

class AbendTest {
    private static final String CAT = "00000000001010001" + "00000010000{";
    private static final String XREF = Support.xref("4111111111111111", "00000000001");
    private static final String ACCT = Support.acct("00000000001", "00000001000{");
    private static final String DISC = Support.disc("DEFAULT", "01", "0001", "00015{");

    private static void assertAbend(Support.Run r, String... tail) {
        assertEquals(16, r.result().rc());
        assertTrue(r.stderr().contains("CEE3ABD: ABEND U0999"));
        assertTrue(r.result().sysout().get(r.result().sysout().size() - 1).equals("ABENDING PROGRAM"));
        List<String> s = r.result().sysout();
        for (int i = 0; i < tail.length; i++) {
            assertEquals(tail[i], s.get(s.size() - 1 - tail.length + i));
        }
        assertTrue(!Files.exists(r.dir().resolve("TRANSACT.txt")));
        assertTrue(!Files.exists(r.dir().resolve("ACCTFILE.txt")));
    }

    @Test
    void missingAccount() throws IOException {
        assertAbend(Support.synthetic(List.of(CAT), List.of(XREF), List.of(), List.of(DISC)),
                "ACCOUNT NOT FOUND: 00000000001", "ERROR READING ACCOUNT FILE", "FILE STATUS IS: NNNN0023");
    }

    @Test
    void missingXref() throws IOException {
        assertAbend(Support.synthetic(List.of(CAT), List.of(), List.of(ACCT), List.of(DISC)),
                "ACCOUNT NOT FOUND: 00000000001", "ERROR READING XREF FILE", "FILE STATUS IS: NNNN0023");
    }

    @Test
    void missingDefaultRate() throws IOException {
        assertAbend(Support.synthetic(List.of(CAT), List.of(XREF), List.of(ACCT), List.of()),
                "ERROR READING DEFAULT DISCLOSURE GROUP", "FILE STATUS IS: NNNN0023");
    }
}
