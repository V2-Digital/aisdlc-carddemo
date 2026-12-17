package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecordIoTest {
    @Test
    void readStripsCrAndPadsToLrecl() throws IOException {
        Path p = Files.createTempFile("rec", ".txt");
        Files.writeString(p, "ab\r\ncd\n");
        assertEquals(List.of("ab   ", "cd   "), RecordFile.read(p, 5));
    }

    @Test
    void writeUsesLfAndKeepsTrailingSpaces() throws IOException {
        Path p = Files.createTempFile("rec", ".txt");
        RecordFile.write(p, List.of("ab   ", "cd   "));
        assertEquals("ab   \ncd   \n", Files.readString(p));
    }

    @Test
    void outputRecordsHaveCorrectLrecl() throws IOException {
        Support.Run r = Support.afterCbtrn02c();
        for (String l : r.file("TRANSACT.txt").split("\n", -1)) {
            assertTrue(l.isEmpty() || l.length() == 350);
        }
        for (String l : r.file("ACCTFILE.txt").split("\n", -1)) {
            assertTrue(l.isEmpty() || l.length() == 300);
        }
        assertFalse(r.file("TRANSACT.txt").contains("\r"));
    }
}
