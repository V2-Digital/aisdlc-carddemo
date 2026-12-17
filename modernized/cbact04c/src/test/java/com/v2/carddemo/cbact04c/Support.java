package com.v2.carddemo.cbact04c;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Test helpers: repo paths and an in-process run in a temp dir. */
final class Support {
    static final Path ROOT = Path.of(System.getProperty("repo.root", "../..")).normalize();
    static final Path ASCII = ROOT.resolve("app/data/ASCII");
    static final Path GOLDEN = ROOT.resolve("legacy/golden");
    static final String PARM = "2022071800";
    static final String NOW = "2022071800000000";

    record Run(Cbact04c.Result result, Path dir, String stdout, String stderr) {
        String file(String name) throws IOException {
            return Files.readString(dir.resolve(name), java.nio.charset.StandardCharsets.ISO_8859_1);
        }
    }

    private Support() {}

    static String read(Path p) throws IOException {
        return Files.readString(p, java.nio.charset.StandardCharsets.ISO_8859_1);
    }

    /** Copies the four input files (by path) into a temp dir and runs the job. */
    static Run run(Path tcat, Path xref, Path acct, Path disc) throws IOException {
        Path d = Files.createTempDirectory("cbact04c");
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ByteArrayOutputStream e = new ByteArrayOutputStream();
        Cbact04c.Files4 f = new Cbact04c.Files4(tcat, xref, acct, d.resolve("ACCTFILE.txt"), disc,
                d.resolve("TRANSACT.txt"));
        Cbact04c.Result r = Cbact04c.run(f, PARM, NOW, new PrintStream(o), new PrintStream(e));
        return new Run(r, d, o.toString(java.nio.charset.StandardCharsets.ISO_8859_1), e.toString());
    }

    static Run stock() throws IOException {
        return run(ASCII.resolve("tcatbal.txt"), ASCII.resolve("cardxref.txt"), ASCII.resolve("acctdata.txt"),
                ASCII.resolve("discgrp.txt"));
    }

    static Run afterCbtrn02c() throws IOException {
        Path g = GOLDEN.resolve("CBTRN02C");
        return run(g.resolve("TCATBALF.txt"), ASCII.resolve("cardxref.txt"), g.resolve("ACCTFILE.txt"),
                ASCII.resolve("discgrp.txt"));
    }

    /** Writes synthetic inputs (lines) into a fresh dir and runs. */
    static Run synthetic(List<String> tcat, List<String> xref, List<String> acct, List<String> disc)
            throws IOException {
        Path in = Files.createTempDirectory("cbact04c-in");
        Files.write(in.resolve("t"), tcat);
        Files.write(in.resolve("x"), xref);
        Files.write(in.resolve("a"), acct);
        Files.write(in.resolve("d"), disc);
        return run(in.resolve("t"), in.resolve("x"), in.resolve("a"), in.resolve("d"));
    }

    static String pad(String s, int n) { return RecordFile.pad(s, n); }

    static String acct(String id, String bal) {
        String r = id + "Y" + bal + pad("", 300 - 24);
        return r;
    }

    static String xref(String card, String acct) { return pad(card, 25) + acct; }

    static String disc(String group, String type, String cat, String rate) {
        return pad(group, 10) + type + cat + rate;
    }
}
