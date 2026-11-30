package com.v2.carddemo.cbact04c;

import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Java port of CBACT04C (INTCALC). Like-for-like, defects D1-D7 preserved (see spec.md). */
public final class InterestCalc {
    private static final BigDecimal MONTHS_100 = BigDecimal.valueOf(1200);
    private static final BigDecimal ZERO2 = new BigDecimal("0.00");

    private final Path tcatbalf, xreffile, discgrp, acctfile, acctOut, transact;
    private final String parm;
    private final Supplier<LocalDateTime> clock;
    private final PrintStream sysout;

    private final Map<String, String> xrefByAcct = new HashMap<>();
    private final Map<String, String> rateByKey = new HashMap<>();
    private final List<String> accounts = new ArrayList<>();
    private final Map<String, Integer> acctIndex = new HashMap<>();
    private final List<String> trans = new ArrayList<>();

    private int suffix;
    private BigDecimal totalInt = ZERO2;

    public InterestCalc(Path tcatbalf, Path xreffile, Path discgrp, Path acctfile, Path acctOut, Path transact,
                        String parm, Supplier<LocalDateTime> clock, PrintStream sysout) {
        this.tcatbalf = tcatbalf;
        this.xreffile = xreffile;
        this.discgrp = discgrp;
        this.acctfile = acctfile;
        this.acctOut = acctOut;
        this.transact = transact;
        this.parm = Datasets.pad(parm == null ? "" : parm, 10); // D6: first 10 chars, space padded
        this.clock = clock;
        this.sysout = sysout;
    }

    /** Runs the job; writes TRANSACT and ACCTFILE on success. Throws AbendException on abend. */
    public void run() throws IOException {
        sysout.println("START OF EXECUTION OF PROGRAM CBACT04C");
        List<String> bal = open(tcatbalf, 50, "ERROR OPENING TRANSACTION CATEGORY BALANCE");
        for (String x : open(xreffile, 50, "ERROR OPENING CROSS REF FILE")) {
            xrefByAcct.putIfAbsent(x.substring(25, 36), x);
        }
        for (String d : open(discgrp, 50, "ERROR OPENING DALY REJECTS FILE")) {
            rateByKey.putIfAbsent(d.substring(0, 16), d);
        }
        accounts.addAll(open(acctfile, 300, "ERROR OPENING ACCOUNT MASTER FILE"));
        for (int i = 0; i < accounts.size(); i++) {
            acctIndex.putIfAbsent(accounts.get(i).substring(0, 11), i);
        }
        if (transact.getParent() != null && !Files.isDirectory(transact.getParent())) {
            fileError("ERROR OPENING TRANSACTION FILE", "35");
        }

        String lastAcct = null;
        String card = null;
        for (String rec : bal) {
            sysout.println(rec);
            String acct = rec.substring(0, 11);
            if (!acct.equals(lastAcct)) {
                if (lastAcct != null) {
                    updateAccount(lastAcct);
                }
                totalInt = ZERO2;
                lastAcct = acct;
                if (!acctIndex.containsKey(acct)) {
                    sysout.println("ACCOUNT NOT FOUND: " + acct);
                    fileError("ERROR READING ACCOUNT FILE", "23");
                }
                String xref = xrefByAcct.get(acct);
                if (xref == null) {
                    sysout.println("ACCOUNT NOT FOUND: " + acct);
                    fileError("ERROR READING XREF FILE", "23");
                }
                card = xref.substring(0, 16);
            }
            String group = accounts.get(acctIndex.get(acct)).substring(112, 122);
            String rest = rec.substring(11, 17); // type(2) + cat(4)
            String d = rateByKey.get(group + rest);
            if (d == null) {
                sysout.println("DISCLOSURE GROUP RECORD MISSING");
                sysout.println("TRY WITH DEFAULT GROUP CODE");
                d = rateByKey.get("DEFAULT   " + rest);
                if (d == null) {
                    fileError("ERROR READING DEFAULT DISCLOSURE GROUP", "23");
                }
            }
            BigDecimal rate = Zoned.decode(d.substring(16, 22), 2);
            if (rate.signum() != 0) {
                BigDecimal catBal = Zoned.decode(rec.substring(17, 28), 2);
                // D2: truncate toward zero, no ROUNDED; D4: S9(9)V99 drops high-order digits
                BigDecimal monthly = Zoned.truncate(
                        catBal.multiply(rate).divide(MONTHS_100, 2, RoundingMode.DOWN), 11, 2);
                totalInt = Zoned.truncate(totalInt.add(monthly), 11, 2);
                writeTransaction(acct, card, monthly);
            }
        }
        // D1: the legacy ELSE branch that would update the last account is unreachable.
        sysout.println("END OF EXECUTION OF PROGRAM CBACT04C");
        Datasets.write(transact, trans, 350);
        Datasets.write(acctOut, accounts, 300);
    }

    private List<String> open(Path p, int lrecl, String msg) throws IOException {
        if (!Files.isRegularFile(p)) {
            fileError(msg, "35");
        }
        return Datasets.read(p, lrecl);
    }

    private void fileError(String msg, String status) {
        if (msg != null) {
            sysout.println(msg);
        }
        sysout.println("FILE STATUS IS: NNNN00" + status);
        sysout.println("ABENDING PROGRAM");
        throw new AbendException("U0999");
    }

    private void updateAccount(String acct) {
        int i = acctIndex.get(acct);
        StringBuilder r = new StringBuilder(accounts.get(i));
        BigDecimal curr = Zoned.decode(r.substring(12, 24), 2);
        BigDecimal now = Zoned.truncate(curr.add(totalInt), 12, 2);
        r.replace(12, 24, Zoned.encode(now, 12, 2));
        String zero = Zoned.encode(BigDecimal.ZERO, 12, 2);
        r.replace(78, 90, zero);  // ACCT-CURR-CYC-CREDIT
        r.replace(90, 102, zero);  // ACCT-CURR-CYC-DEBIT
        accounts.set(i, r.toString());
    }

    private void writeTransaction(String acct, String card, BigDecimal amt) {
        suffix = (suffix + 1) % 1_000_000; // D3: silent wrap
        LocalDateTime t = clock.get();
        String ts = String.format("%04d-%02d-%02d-%02d.%02d.%02d.%02d0000", t.getYear(), t.getMonthValue(),
                t.getDayOfMonth(), t.getHour(), t.getMinute(), t.getSecond(), t.getNano() / 10_000_000);
        String rec = parm.substring(0, 10) + String.format("%06d", suffix)
                + "01" + "0005"
                + Datasets.pad("System", 10)
                + Datasets.pad("Int. for a/c " + acct, 100)
                + Zoned.encode(amt, 11, 2)
                + "000000000"
                + " ".repeat(50) + " ".repeat(50) + " ".repeat(10)
                + Datasets.pad(card, 16)
                + ts + ts
                + " ".repeat(20);
        trans.add(rec);
    }
}
