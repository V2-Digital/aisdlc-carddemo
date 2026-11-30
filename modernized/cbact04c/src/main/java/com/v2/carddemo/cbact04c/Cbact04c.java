package com.v2.carddemo.cbact04c;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Java 21 port of CBACT04C (interest calculation). Behaviour-preserving, defects included. */
public final class Cbact04c {
    private static final BigDecimal D1200 = new BigDecimal(1200);

    /** Thrown where the COBOL program performs 9999-ABEND-PROGRAM. */
    static final class Abend extends RuntimeException {
        Abend() { super("ABENDING PROGRAM", null, false, false); }
    }

    private final List<String> sysout = new ArrayList<>();

    private void display(String s) { sysout.add(s); }

    /** Runs the job; returns the return code (0, or 16 on abend). */
    public static int run(String parm, Path inDir, Path outDir, Clock clock) throws IOException {
        return new Cbact04c().execute(parm, inDir, outDir, clock);
    }

    private int execute(String parm, Path inDir, Path outDir, Clock clock) throws IOException {
        Files.createDirectories(outDir);
        List<String> trans = new ArrayList<>();
        Map<String, String> accts = new TreeMap<>();
        int rc = 0;
        try {
            display("START OF EXECUTION OF PROGRAM CBACT04C");
            List<String> tcat = open(inDir, "TCATBALF", 50, "ERROR OPENING TRANSACTION CATEGORY BALANCE", false);
            List<String> xref = open(inDir, "XREFFILE", 50, "ERROR OPENING CROSS REF FILE", true);
            List<String> disc = open(inDir, "DISCGRP", 50, "ERROR OPENING DALY REJECTS FILE", false);
            List<String> acctIn = open(inDir, "ACCTFILE", 300, "ERROR OPENING ACCOUNT MASTER FILE", false);
            for (String a : acctIn) accts.put(a.substring(0, 11), a);
            Map<String, String> rates = new TreeMap<>();
            for (String d : disc) rates.put(d.substring(0, 16), d);
            tcat.sort(Comparator.comparing(r -> r.substring(0, 17))); // stable: KSDS key order

            String parm10 = RecordIo.pad(parm, 10);
            int counter = 0;
            boolean first = true;
            String lastAcct = " ".repeat(11);
            BigDecimal total = BigDecimal.ZERO;
            String acct = null;
            String card = null;
            for (String rec : tcat) {
                display(rec);
                String acctId = rec.substring(0, 11);
                if (!acctId.equals(lastAcct)) {
                    if (!first) rewrite(accts, acct, total);
                    else first = false;
                    total = BigDecimal.ZERO;
                    lastAcct = acctId;
                    acct = accts.get(acctId);
                    if (acct == null) notFound(acctId, "ERROR READING ACCOUNT FILE");
                    String x = null;
                    for (String r : xref) {
                        if (r.substring(25, 36).equals(acctId)) { x = r; break; }
                    }
                    if (x == null) notFound(acctId, "ERROR READING XREF FILE");
                    card = x.substring(0, 16);
                }
                String suffix = rec.substring(11, 17); // type(2) + cat(4)
                String group = acct.substring(112, 122);
                String row = rates.get(group + suffix);
                if (row == null) {
                    display("DISCLOSURE GROUP RECORD MISSING");
                    display("TRY WITH DEFAULT GROUP CODE");
                    row = rates.get(RecordIo.pad("DEFAULT", 10) + suffix);
                    if (row == null) {
                        display("ERROR READING DEFAULT DISCLOSURE GROUP");
                        display("FILE STATUS IS: NNNN0023");
                        throw new Abend();
                    }
                }
                BigDecimal rate = Zoned.decode(row.substring(16, 22), 2);
                if (rate.signum() != 0) {
                    BigDecimal bal = Zoned.decode(rec.substring(17, 28), 2);
                    BigDecimal monthly = Zoned.fit(bal.multiply(rate).divide(D1200, 2, RoundingMode.DOWN), 11, 2);
                    total = Zoned.fit(total.add(monthly), 11, 2);
                    counter = (counter + 1) % 1_000_000;
                    trans.add(tran(parm10, counter, acctId, monthly, card, clock));
                }
            }
            // R1 (legacy defect, preserved): the last account is never rewritten.
            display("END OF EXECUTION OF PROGRAM CBACT04C");
            RecordIo.write(outDir.resolve("TRANSACT.txt"), trans);
            RecordIo.write(outDir.resolve("ACCTFILE.txt"), new ArrayList<>(accts.values()));
        } catch (Abend e) {
            display("ABENDING PROGRAM");
            System.err.println("CEE3ABD: ABEND U0999");
            rc = 16;
        }
        RecordIo.write(outDir.resolve("SYSOUT.txt"), sysout);
        Files.writeString(outDir.resolve("RC.txt"), rc + "\n");
        return rc;
    }

    private List<String> open(Path dir, String dd, int lrecl, String msg, boolean status) throws IOException {
        Path f = dir.resolve(dd + ".txt");
        if (!Files.isReadable(f)) {
            display(msg + (status ? "35" : ""));
            display("FILE STATUS IS: NNNN0035");
            throw new Abend();
        }
        return RecordIo.read(f, lrecl);
    }

    private void notFound(String id, String msg) {
        display("ACCOUNT NOT FOUND: " + id);
        display(msg);
        display("FILE STATUS IS: NNNN0023");
        throw new Abend();
    }

    private static void rewrite(Map<String, String> accts, String acct, BigDecimal total) {
        BigDecimal bal = Zoned.decode(acct.substring(12, 24), 2);
        String upd = acct.substring(0, 12) + Zoned.encode(bal.add(total), 12, 2)
                + acct.substring(24, 78) + Zoned.encode(BigDecimal.ZERO, 12, 2)
                + Zoned.encode(BigDecimal.ZERO, 12, 2) + acct.substring(102);
        accts.put(acct.substring(0, 11), upd);
    }

    private static String tran(String parm10, int counter, String acctId, BigDecimal amt, String card, Clock clock) {
        ZonedDateTime t = ZonedDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        String ts = String.format("%04d-%02d-%02d-%02d.%02d.%02d.%02d0000", t.getYear(), t.getMonthValue(),
                t.getDayOfMonth(), t.getHour(), t.getMinute(), t.getSecond(), t.getNano() / 10_000_000);
        return parm10 + String.format("%06d", counter) + "01" + "0005" + RecordIo.pad("System", 10)
                + RecordIo.pad("Int. for a/c " + acctId, 100) + Zoned.encode(amt, 11, 2) + "000000000"
                + " ".repeat(110) + card + ts + ts + " ".repeat(20);
    }

    /** Usage: Cbact04c PARM-DATE IN_DIR OUT_DIR. Clock: CARDDEMO_CURRENT_DATE (YYYYMMDDHHMMSSss, UTC) if set. */
    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.err.println("usage: Cbact04c <PARM-DATE> <IN_DIR> <OUT_DIR>");
            System.exit(2);
        }
        Clock clock = Clock.system(ZoneOffset.UTC);
        String env = System.getenv("CARDDEMO_CURRENT_DATE");
        if (env != null && env.length() >= 16) {
            ZonedDateTime t = ZonedDateTime.of(Integer.parseInt(env.substring(0, 4)),
                    Integer.parseInt(env.substring(4, 6)), Integer.parseInt(env.substring(6, 8)),
                    Integer.parseInt(env.substring(8, 10)), Integer.parseInt(env.substring(10, 12)),
                    Integer.parseInt(env.substring(12, 14)), Integer.parseInt(env.substring(14, 16)) * 10_000_000,
                    ZoneOffset.UTC);
            clock = Clock.fixed(Instant.from(t), ZoneOffset.UTC);
        }
        System.exit(run(args[0], Path.of(args[1]), Path.of(args[2]), clock));
    }
}
