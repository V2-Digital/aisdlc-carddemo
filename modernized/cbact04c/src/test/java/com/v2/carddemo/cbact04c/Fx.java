package com.v2.carddemo.cbact04c;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Synthetic fixture builder + runner. */
final class Fx {
    static final Path ROOT = Path.of("../..").toAbsolutePath().normalize();
    static final LocalDateTime T = LocalDateTime.of(2022, 7, 18, 0, 0, 0);

    final Path dir;
    final List<String> tcat = new ArrayList<>(), xref = new ArrayList<>(), disc = new ArrayList<>(), acct = new ArrayList<>();
    String sysout = "";
    List<String> trans, accts;

    Fx(Path dir) { this.dir = dir; }

    static String pad(String s, int n) { return Datasets.pad(s, n); }

    Fx tcat(String a, String type, String cat, String bal) {
        tcat.add(pad(a + type + cat + Zoned.encode(new BigDecimal(bal), 11, 2), 50));
        return this;
    }
    Fx xref(String a, String card) { xref.add(pad(card + " ".repeat(9) + a, 50)); return this; }
    Fx disc(String group, String type, String cat, String rate) {
        disc.add(pad(pad(group, 10) + type + cat + Zoned.encode(new BigDecimal(rate), 6, 2), 50));
        return this;
    }
    Fx acct(String a, String bal, String group) {
        String z = Zoned.encode(new BigDecimal("5.00"), 12, 2);
        acct.add(pad(a + "Y" + Zoned.encode(new BigDecimal(bal), 12, 2) + "X".repeat(24) + "D".repeat(30)
                + z + z + "ZIPZIPZIPZ" + pad(group, 10) + "F".repeat(178), 300));
        return this;
    }
    /** Standard single-group world: acct(s) with blank group, DEFAULT 01/0001 rate 15. */
    Fx std(String... accts) {
        for (String a : accts) { acct(a, "100.00", ""); xref(a, "4" + a + "00000".substring(0, 4)); }
        return disc("DEFAULT", "01", "0001", "15.00");
    }

    int run(String parm) throws IOException { return run(parm, T); }

    int run(String parm, LocalDateTime t) throws IOException {
        Datasets.write(dir.resolve("TCATBALF"), tcat, 50);
        Datasets.write(dir.resolve("XREFFILE"), xref, 50);
        Datasets.write(dir.resolve("DISCGRP"), disc, 50);
        Datasets.write(dir.resolve("ACCTFILE"), acct, 300);
        return exec(dir.resolve("TCATBALF"), dir.resolve("XREFFILE"), dir.resolve("DISCGRP"),
                dir.resolve("ACCTFILE"), dir.resolve("ACCT.out"), dir.resolve("TRANSACT.out"), parm, t);
    }

    int exec(Path tc, Path xr, Path dg, Path ac, Path acOut, Path tr, String parm, LocalDateTime t) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        PrintStream ps = new PrintStream(bo, false, StandardCharsets.ISO_8859_1);
        int rc = 0;
        try {
            new InterestCalc(tc, xr, dg, ac, acOut, tr, parm, () -> t, ps).run();
            trans = Datasets.read(tr, 350);
            accts = Datasets.read(acOut, 300);
        } catch (AbendException e) {
            rc = 16;
        }
        ps.flush();
        sysout = bo.toString(StandardCharsets.ISO_8859_1).replace("\r", "");
        return rc;
    }

    static String amount(String tranRec) { return tranRec.substring(Datasets.pad("", 0).length() + 16 + 2 + 4 + 10 + 100, 16 + 2 + 4 + 10 + 100 + 11); }
    static String bal(String acctRec) { return acctRec.substring(12, 24); }
}
