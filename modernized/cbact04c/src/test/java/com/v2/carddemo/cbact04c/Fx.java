package com.v2.carddemo.cbact04c;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

/** Synthetic fixture builders and a runner. */
final class Fx {
    static final Clock CLOCK = Clock.fixed(Instant.parse("2022-07-18T00:00:00Z"), ZoneOffset.UTC);

    static String tcat(String acct, String type, String cat, String bal) {
        return RecordIo.pad(acct + type + cat + bal, 50);
    }

    static String xref(String card, String acct) {
        return RecordIo.pad(card + " ".repeat(9) + acct, 50);
    }

    static String disc(String group, String type, String cat, String rate) {
        return RecordIo.pad(RecordIo.pad(group, 10) + type + cat + rate, 50);
    }

    static String acct(String id, String bal, String group) {
        StringBuilder sb = new StringBuilder(" ".repeat(300));
        sb.replace(0, 11, id).replace(11, 12, "Y").replace(12, 24, bal);
        sb.replace(78, 90, "00000000100{").replace(90, 102, "00000000200{").replace(112, 122, RecordIo.pad(group, 10));
        return sb.toString();
    }

    static String id(int n) { return String.format("%011d", n); }

    static Path inputs(Path dir, List<String> tcat, List<String> xref, List<String> acct, List<String> disc)
            throws IOException {
        Files.createDirectories(dir);
        RecordIo.write(dir.resolve("TCATBALF.txt"), tcat);
        RecordIo.write(dir.resolve("XREFFILE.txt"), xref);
        RecordIo.write(dir.resolve("ACCTFILE.txt"), acct);
        RecordIo.write(dir.resolve("DISCGRP.txt"), disc);
        return dir;
    }

    static int run(Path in, Path out) throws IOException {
        return Cbact04c.run("2022071800", in, out, CLOCK);
    }

    static List<String> lines(Path f) throws IOException { return Files.readAllLines(f); }

    static BigDecimal bd(String s) { return new BigDecimal(s); }
}
