package com.v2.carddemo.cbact04c;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** CLI: --input-dir D --output-dir O --parm 2022071800 [--clock YYYYMMDDHHMMSSss]. */
public final class Main {
    private Main() {}

    public static void main(String[] args) throws IOException {
        Path in = null;
        Path out = null;
        String parm = "";
        Clock clock = Clock.systemUTC();
        for (int i = 0; i + 1 < args.length; i += 2) {
            switch (args[i]) {
                case "--input-dir" -> in = Path.of(args[i + 1]);
                case "--output-dir" -> out = Path.of(args[i + 1]);
                case "--parm" -> parm = args[i + 1];
                case "--clock" -> clock = Clock.fixed(parseClock(args[i + 1]), ZoneOffset.UTC);
                default -> usage();
            }
        }
        if (in == null || out == null) {
            usage();
        }
        Files.createDirectories(out);
        try (OutputStream file = Files.newOutputStream(out.resolve("SYSOUT.txt"));
             PrintStream sysout = new PrintStream(new Tee(System.out, file), false, "ISO-8859-1")) {
            int rc = new Cbact04c(in, out, parm, clock, sysout, System.err).run();
            sysout.flush();
            System.exit(rc);
        }
    }

    static Instant parseClock(String s) {
        if (s.length() != 16) {
            throw new IllegalArgumentException("--clock must be YYYYMMDDHHMMSSss");
        }
        LocalDateTime t = LocalDateTime.of(
                Integer.parseInt(s.substring(0, 4)), Integer.parseInt(s.substring(4, 6)),
                Integer.parseInt(s.substring(6, 8)), Integer.parseInt(s.substring(8, 10)),
                Integer.parseInt(s.substring(10, 12)), Integer.parseInt(s.substring(12, 14)),
                Integer.parseInt(s.substring(14, 16)) * 10_000_000);
        return t.toInstant(ZoneOffset.UTC);
    }

    private static void usage() {
        System.err.println("usage: --input-dir D --output-dir O --parm PARM [--clock YYYYMMDDHHMMSSss]");
        System.exit(2);
    }

    private static final class Tee extends OutputStream {
        private final OutputStream a;
        private final OutputStream b;

        Tee(OutputStream a, OutputStream b) {
            this.a = a;
            this.b = b;
        }

        @Override public void write(int c) throws IOException { a.write(c); b.write(c); }
        @Override public void write(byte[] buf, int off, int len) throws IOException {
            a.write(buf, off, len);
            b.write(buf, off, len);
        }
        @Override public void flush() throws IOException { a.flush(); b.flush(); }
    }
}
