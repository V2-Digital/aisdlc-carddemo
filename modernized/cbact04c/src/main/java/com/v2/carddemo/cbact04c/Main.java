package com.v2.carddemo.cbact04c;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** {@code java -jar cbact04c.jar <PARM> <IN_DIR> <OUT_DIR> [--now=YYYYMMDDHHMMSSss]} */
public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("usage: cbact04c <PARM> <IN_DIR> <OUT_DIR> [--now=YYYYMMDDHHMMSSss]");
            System.exit(2);
        }
        Clock clock = Clock.systemUTC();
        for (int i = 3; i < args.length; i++) {
            if (args[i].startsWith("--now=")) {
                clock = fixed(args[i].substring(6));
            }
        }
        int rc = new Cbact04c(args[0], Path.of(args[1]), Path.of(args[2]), clock).run();
        System.exit(rc);
    }

    static Clock fixed(String yyyymmddhhmmsshh) {
        String s = yyyymmddhhmmsshh;
        LocalDateTime t = LocalDateTime.of(Integer.parseInt(s.substring(0, 4)), Integer.parseInt(s.substring(4, 6)),
                Integer.parseInt(s.substring(6, 8)), Integer.parseInt(s.substring(8, 10)),
                Integer.parseInt(s.substring(10, 12)), Integer.parseInt(s.substring(12, 14)),
                Integer.parseInt(s.substring(14, 16)) * 10_000_000);
        Instant i = t.toInstant(ZoneOffset.UTC);
        return Clock.fixed(i, ZoneOffset.UTC);
    }
}
