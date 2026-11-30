package com.v2.carddemo.cbact04c;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.function.Supplier;

/** Entry point: {@code java -jar cbact04c.jar <PARM>}; datasets from DD_&lt;NAME&gt; env vars. */
public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, false, StandardCharsets.ISO_8859_1);
        InterestCalc job = new InterestCalc(dd("TCATBALF"), dd("XREFFILE"), dd("DISCGRP"), dd("ACCTFILE"),
                acctOut(), dd("TRANSACT"), args.length > 0 ? args[0] : "", clockFromEnv(), out);
        int rc = 0;
        try {
            job.run();
        } catch (AbendException e) {
            System.err.println("CEE3ABD: ABEND U0999");
            rc = 16;
        }
        out.flush();
        System.exit(rc);
    }

    /** Updated account master goes to DD_ACCTFILE_OUT when set, else rewrites DD_ACCTFILE in place. */
    private static Path acctOut() {
        String p = System.getenv("DD_ACCTFILE_OUT");
        return p != null ? Path.of(p) : dd("ACCTFILE");
    }

    private static Path dd(String name) {
        String p = System.getenv("DD_" + name);
        if (p == null) {
            p = "/nonexistent/" + name;
        }
        return Path.of(p);
    }

    static Supplier<LocalDateTime> clockFromEnv() {
        String s = System.getenv("CARDDEMO_CURRENT_DATE");
        if (s == null) {
            s = System.getenv("COB_CURRENT_DATE");
        }
        if (s == null || s.length() < 16) {
            return () -> LocalDateTime.now(ZoneOffset.UTC);
        }
        return fixed(s);
    }

    /** Frozen clock from YYYYMMDDHHMMSSss. */
    static Supplier<LocalDateTime> fixed(String s) {
        LocalDateTime t = LocalDateTime.of(Integer.parseInt(s.substring(0, 4)), Integer.parseInt(s.substring(4, 6)),
                Integer.parseInt(s.substring(6, 8)), Integer.parseInt(s.substring(8, 10)),
                Integer.parseInt(s.substring(10, 12)), Integer.parseInt(s.substring(12, 14)),
                Integer.parseInt(s.substring(14, 16)) * 10_000_000);
        return () -> t;
    }
}
