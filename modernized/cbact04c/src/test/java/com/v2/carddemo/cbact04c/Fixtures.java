package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Shared helpers: repo paths, input staging, run and read-back. */
final class Fixtures {
    static final Path ROOT = Path.of(System.getProperty("repo.root")).normalize();
    static final Path SAMPLE = ROOT.resolve("app/data/ASCII");
    static final Path GOLDEN = ROOT.resolve("legacy/golden");
    static final String NOW = "2022071800000000";

    private Fixtures() {}

    static String read(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.ISO_8859_1);
    }

    static void put(Path dir, String dd, String content) throws IOException {
        Files.writeString(dir.resolve(dd + ".txt"), content, StandardCharsets.ISO_8859_1);
    }

    /** Stock sample inputs staged under their DD names. */
    static void stock(Path dir) throws IOException {
        Files.copy(SAMPLE.resolve("tcatbal.txt"), dir.resolve("TCATBALF.txt"));
        Files.copy(SAMPLE.resolve("cardxref.txt"), dir.resolve("XREFFILE.txt"));
        Files.copy(SAMPLE.resolve("acctdata.txt"), dir.resolve("ACCTFILE.txt"));
        Files.copy(SAMPLE.resolve("discgrp.txt"), dir.resolve("DISCGRP.txt"));
    }

    static int run(Path in, Path out) throws IOException {
        return new Cbact04c("2022071800", in, out, Main.fixed(NOW)).run();
    }

    static List<String> lines(Path p) throws IOException {
        return Files.readAllLines(p, StandardCharsets.ISO_8859_1);
    }

    static String sysout(Path out) throws IOException {
        return read(out.resolve("SYSOUT.txt"));
    }

    static String acct(String id, String bal, String credit, String debit, String group) {
        StringBuilder b = new StringBuilder(Records.pad(id + "Y" + bal, 300));
        b.replace(Records.ACCT_CYC_CREDIT, Records.ACCT_CYC_CREDIT + 12, credit);
        b.replace(Records.ACCT_CYC_DEBIT, Records.ACCT_CYC_DEBIT + 12, debit);
        b.replace(Records.ACCT_GROUP, Records.ACCT_GROUP + 10, Records.pad(group, 10));
        return b + "\n";
    }

    static String tcat(String acct, String type, String cat, String bal) {
        return Records.pad(acct + type + cat + bal, 50) + "\n";
    }

    static String xref(String card, String acct) {
        return Records.pad(card + "000000001" + acct, 50) + "\n";
    }

    static String disc(String group, String type, String cat, String rate) {
        return Records.pad(Records.pad(group, 10) + type + cat + rate, 50) + "\n";
    }

    static void assertSame(Path expectedDir, Path actualDir, String... files) throws IOException {
        for (String f : files) {
            assertEquals(read(expectedDir.resolve(f)), read(actualDir.resolve(f)), f);
        }
    }
}
