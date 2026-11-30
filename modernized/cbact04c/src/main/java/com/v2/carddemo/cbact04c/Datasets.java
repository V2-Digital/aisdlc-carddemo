package com.v2.carddemo.cbact04c;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Fixed-width text datasets: one record per line, LF, padded to LRECL. */
public final class Datasets {
    private Datasets() {}

    public static List<String> read(Path file, int lrecl) throws IOException {
        List<String> out = new ArrayList<>();
        String text = Files.readString(file, StandardCharsets.ISO_8859_1);
        for (String line : text.split("\n", -1)) {
            if (line.endsWith("\r")) {
                line = line.substring(0, line.length() - 1);
            }
            if (line.isEmpty()) {
                continue;
            }
            out.add(pad(line, lrecl));
        }
        return out;
    }

    public static void write(Path file, List<String> records, int lrecl) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (String r : records) {
            sb.append(pad(r, lrecl)).append('\n');
        }
        Files.writeString(file, sb, StandardCharsets.ISO_8859_1);
    }

    public static String pad(String s, int n) {
        if (s.length() >= n) {
            return s.substring(0, n);
        }
        return s + " ".repeat(n - s.length());
    }
}
