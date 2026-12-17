package com.v2.carddemo.cbact04c;

import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Java 21 port of CBACT04C (INTCALC): monthly interest per account / transaction category. */
public final class Cbact04c {

    /** Fatal condition; the COBOL program calls CEE3ABD (U0999). */
    public static final class Abend extends RuntimeException {
        Abend() { super("ABEND U0999"); }
    }

    /** DD name to file locations. {@code acctOut} is where the updated ACCTFILE is written. */
    public record Files4(Path tcatbalf, Path xreffile, Path acctIn, Path acctOut, Path discgrp, Path transact) {}

    /** Result of an in-process run. */
    public record Result(int rc, List<String> sysout, List<String> transact, List<String> accounts) {}

    private Cbact04c() {}

    public static void main(String[] args) throws IOException {
        String parm = null;
        String now = null;
        Map<String, String> dd = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--parm" -> parm = args[++i];
                case "--now" -> now = args[++i];
                case "--dd" -> {
                    String[] kv = args[++i].split("=", 2);
                    dd.put(kv[0], kv[1]);
                }
                default -> usage();
            }
        }
        if (parm == null || parm.length() != 10 || !dd.keySet().containsAll(
                List.of("TCATBALF", "XREFFILE", "ACCTFILE", "DISCGRP", "TRANSACT"))) {
            usage();
        }
        if (now == null) {
            now = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSS")
                    .format(LocalDateTime.now(ZoneOffset.UTC));
        }
        String[] acct = dd.get("ACCTFILE").split(":", 2);
        Path acctIn = Path.of(acct[0]);
        Path acctOut = Path.of(acct.length > 1 ? acct[1] : acct[0]);
        Files4 f = new Files4(Path.of(dd.get("TCATBALF")), Path.of(dd.get("XREFFILE")), acctIn, acctOut,
                Path.of(dd.get("DISCGRP")), Path.of(dd.get("TRANSACT")));
        Result r = run(f, parm, now, System.out, System.err);
        System.exit(r.rc());
    }

    private static void usage() {
        System.err.println("usage: --parm <10 chars> [--now YYYYMMDDHHMMSSss] --dd TCATBALF=<p> --dd XREFFILE=<p> "
                + "--dd ACCTFILE=<in>[:<out>] --dd DISCGRP=<p> --dd TRANSACT=<p>");
        System.exit(2);
    }

    /** Runs the job; writes outputs only on success. SYSOUT lines go to {@code out}, the abend line to {@code err}. */
    public static Result run(Files4 f, String parm, String now, PrintStream out, PrintStream err) throws IOException {
        List<String> sysout = new ArrayList<>();
        try {
            Job job = new Job(f, parm, now, sysout);
            job.execute();
            RecordFile.write(f.transact(), job.trans);
            RecordFile.write(f.acctOut(), job.accts.values());
            sysout.forEach(out::println);
            return new Result(0, sysout, job.trans, new ArrayList<>(job.accts.values()));
        } catch (Abend a) {
            sysout.forEach(out::println);
            err.println("CEE3ABD: ABEND U0999");
            return new Result(16, sysout, List.of(), List.of());
        }
    }

    private static final class Job {
        final Files4 f;
        final String parm;
        final String ts;
        final List<String> sysout;
        final List<String> trans = new ArrayList<>();
        final Map<String, String> accts = new TreeMap<>();
        final Map<String, String> xref = new HashMap<>();
        final Map<String, String> disc = new HashMap<>();
        List<String> tcatbal;

        Job(Files4 f, String parm, String now, List<String> sysout) {
            this.f = f;
            this.parm = parm;
            this.sysout = sysout;
            // YYYYMMDDHHMMSShh -> YYYY-MM-DD-HH.MM.SS.hh0000
            this.ts = now.substring(0, 4) + "-" + now.substring(4, 6) + "-" + now.substring(6, 8) + "-"
                    + now.substring(8, 10) + "." + now.substring(10, 12) + "." + now.substring(12, 14) + "."
                    + now.substring(14, 16) + "0000";
        }

        void display(String s) { sysout.add(s); }

        /** ABENDING PROGRAM then abend. */
        Abend abend() {
            display("ABENDING PROGRAM");
            return new Abend();
        }

        void load(Path p, int lrecl, String openMsg, java.util.function.Consumer<List<String>> sink) {
            try {
                if (!Files.isReadable(p)) {
                    throw new IOException("missing");
                }
                sink.accept(RecordFile.read(p, lrecl));
            } catch (IOException e) {
                display(openMsg);
                display("FILE STATUS IS: NNNN0035");
                throw abend();
            }
        }

        void execute() {
            display("START OF EXECUTION OF PROGRAM CBACT04C");
            load(f.tcatbalf(), Records.TCATBAL_LEN, "ERROR OPENING TRANSACTION CATEGORY BALANCE", l -> {
                tcatbal = new ArrayList<>(l);
                tcatbal.sort(Comparator.comparing(r -> r.substring(0, 17)));
            });
            load(f.xreffile(), Records.XREF_LEN, "ERROR OPENING CROSS REF FILE", l -> {
                l.stream().sorted(Comparator.comparing(r -> r.substring(0, 16)))
                        .forEach(r -> xref.putIfAbsent(Records.xrefAcct(r), r));
            });
            load(f.discgrp(), Records.DISCGRP_LEN, "ERROR OPENING DALY REJECTS FILE",
                    l -> l.forEach(r -> disc.put(r.substring(0, 16), r)));
            load(f.acctIn(), Records.ACCT_LEN, "ERROR OPENING ACCOUNT MASTER FILE",
                    l -> l.forEach(r -> accts.put(Records.acctId(r), r)));

            String lastAcct = null;
            String acct = null;
            String card = null;
            BigDecimal total = BigDecimal.ZERO;
            int suffix = 0;
            // The COBOL EOF branch that would update the last account is unreachable (D1): not ported.
            for (String rec : tcatbal) {
                display(rec);
                String acctId = Records.catAcctId(rec);
                if (!acctId.equals(lastAcct)) {
                    if (lastAcct != null) {
                        accts.put(lastAcct, Records.acctUpdate(acct, Records.acctCurrBal(acct).add(total)));
                    }
                    total = BigDecimal.ZERO;
                    lastAcct = acctId;
                    acct = accts.get(acctId);
                    if (acct == null) {
                        notFound(acctId, "ERROR READING ACCOUNT FILE");
                    }
                    String x = xref.get(acctId);
                    if (x == null) {
                        notFound(acctId, "ERROR READING XREF FILE");
                    }
                    card = Records.xrefCard(x);
                }
                String group = Records.acctGroupId(acct);
                String key = group + Records.catTypeCd(rec) + Records.catCd(rec);
                String d = disc.get(key);
                if (d == null) {
                    display("DISCLOSURE GROUP RECORD MISSING");
                    display("TRY WITH DEFAULT GROUP CODE");
                    d = disc.get(RecordFile.pad("DEFAULT", 10) + Records.catTypeCd(rec) + Records.catCd(rec));
                    if (d == null) {
                        display("ERROR READING DEFAULT DISCLOSURE GROUP");
                        display("FILE STATUS IS: NNNN0023");
                        throw abend();
                    }
                }
                BigDecimal rate = Records.disRate(d);
                if (rate.signum() != 0) {
                    BigDecimal monthly = Zoned.truncate(
                            Records.catBal(rec).multiply(rate).divide(BigDecimal.valueOf(1200), 2, RoundingMode.DOWN),
                            9, 2);
                    total = Zoned.truncate(total.add(monthly), 9, 2);
                    suffix = (suffix + 1) % 1_000_000;
                    String id = parm + String.format("%06d", suffix);
                    trans.add(Records.tran(id, card, acctId, monthly, ts));
                }
            }
            display("END OF EXECUTION OF PROGRAM CBACT04C");
        }

        void notFound(String acctId, String msg) {
            display("ACCOUNT NOT FOUND: " + acctId);
            display(msg);
            display("FILE STATUS IS: NNNN0023");
            throw abend();
        }
    }
}
