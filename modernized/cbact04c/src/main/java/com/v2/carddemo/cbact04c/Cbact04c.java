package com.v2.carddemo.cbact04c;

import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Java rewrite of CBACT04C (INTCALC): monthly interest per transaction category balance.
 * Behaviour-preserving, including known legacy defects (see README).
 */
public final class Cbact04c {
    static final int TCAT_LEN = 50;
    static final int XREF_LEN = 50;
    static final int DISC_LEN = 50;
    static final int ACCT_LEN = 300;
    static final int TRAN_LEN = 350;

    /** Raised where the COBOL performs 9999-ABEND-PROGRAM. */
    private static final class Abend extends RuntimeException {
        Abend() {
            super(null, null, false, false);
        }
    }

    private final Path inputDir;
    private final Path outputDir;
    private final String parm;
    private final Clock clock;
    private final PrintStream sysout;
    private final PrintStream syserr;

    private final List<String> transactions = new ArrayList<>();
    private final Map<String, String> accounts = new TreeMap<>();
    private final Map<String, String> discgrp = new HashMap<>();
    private final Map<String, String> xrefByAcct = new HashMap<>();
    private int tranSuffix;

    public Cbact04c(Path inputDir, Path outputDir, String parm, Clock clock,
                    PrintStream sysout, PrintStream syserr) {
        this.inputDir = inputDir;
        this.outputDir = outputDir;
        this.parm = RecordFile.fit(parm == null ? "" : parm, 10);
        this.clock = clock;
        this.sysout = sysout;
        this.syserr = syserr;
    }

    /** Runs the job and returns the return code (0, or 16 on abend). */
    public int run() throws IOException {
        boolean opened = false;
        int rc = 0;
        try {
            display("START OF EXECUTION OF PROGRAM CBACT04C");
            List<String> tcat = open("TCATBALF", TCAT_LEN, "ERROR OPENING TRANSACTION CATEGORY BALANCE");
            List<String> xref = open("XREFFILE", XREF_LEN, "ERROR OPENING CROSS REF FILE");
            List<String> disc = open("DISCGRP", DISC_LEN, "ERROR OPENING DALY REJECTS FILE");
            List<String> acct = open("ACCTFILE", ACCT_LEN, "ERROR OPENING ACCOUNT MASTER FILE");
            opened = true;
            load(xref, disc, acct);
            process(tcat);
            display("END OF EXECUTION OF PROGRAM CBACT04C");
        } catch (Abend a) {
            syserr.print("CEE3ABD: ABEND U0999\n");
            rc = 16;
        }
        if (opened) {
            Files.createDirectories(outputDir);
            RecordFile.write(outputDir.resolve("TRANSACT.txt"), transactions);
            RecordFile.write(outputDir.resolve("ACCTFILE.txt"), new ArrayList<>(accounts.values()));
        }
        return rc;
    }

    private List<String> open(String dd, int lrecl, String message) throws IOException {
        Path p = inputDir.resolve(dd + ".txt");
        if (!Files.isRegularFile(p)) {
            display(message);
            ioStatus("0035");
            throw abend();
        }
        return RecordFile.read(p, lrecl);
    }

    private void load(List<String> xref, List<String> disc, List<String> acct) {
        // XREFFILE is a KSDS on card number; the alternate key (account id) returns the first card.
        List<String> byCard = new ArrayList<>(xref);
        byCard.sort((a, b) -> a.substring(0, 16).compareTo(b.substring(0, 16)));
        for (String x : byCard) {
            xrefByAcct.putIfAbsent(x.substring(25, 36), x);
        }
        for (String d : disc) {
            discgrp.put(d.substring(0, 16), d);
        }
        for (String a : acct) {
            accounts.put(a.substring(0, 11), a);
        }
    }

    private void process(List<String> tcat) {
        String lastAcct = RecordFile.fit("", 11);
        boolean first = true;
        BigDecimal totalInt = BigDecimal.ZERO.setScale(2);
        String account = null;
        String xrefRec = null;
        for (String rec : tcat) {
            display(rec);
            String acctId = rec.substring(0, 11);
            if (!acctId.equals(lastAcct)) {
                if (!first) {
                    updateAccount(account, totalInt);
                } else {
                    first = false;
                }
                totalInt = BigDecimal.ZERO.setScale(2);
                lastAcct = acctId;
                account = accounts.get(acctId);
                if (account == null) {
                    display("ACCOUNT NOT FOUND: " + acctId);
                    display("ERROR READING ACCOUNT FILE");
                    ioStatus("0023");
                    throw abend();
                }
                xrefRec = xrefByAcct.get(acctId);
                if (xrefRec == null) {
                    display("ACCOUNT NOT FOUND: " + acctId);
                    display("ERROR READING XREF FILE");
                    ioStatus("0023");
                    throw abend();
                }
            }
            String type = rec.substring(11, 13);
            String cat = rec.substring(13, 17);
            BigDecimal rate = interestRate(account.substring(112, 122) + type + cat, type + cat);
            if (rate.signum() != 0) {
                BigDecimal bal = Zoned.decode(rec.substring(17, 28), 2);
                BigDecimal monthly = Zoned.wrap(
                        bal.multiply(rate).divide(BigDecimal.valueOf(1200), 2, RoundingMode.DOWN), 11, 2);
                totalInt = Zoned.wrap(totalInt.add(monthly), 11, 2);
                writeTransaction(acctId, xrefRec.substring(0, 16), monthly);
            }
        }
        // D1 (preserved): the last account is never updated; the COBOL loop exits at EOF first.
    }

    private BigDecimal interestRate(String key, String typeCat) {
        String d = discgrp.get(key);
        if (d == null) {
            display("DISCLOSURE GROUP RECORD MISSING");
            display("TRY WITH DEFAULT GROUP CODE");
            d = discgrp.get(RecordFile.fit("DEFAULT", 10) + typeCat);
            if (d == null) {
                display("ERROR READING DEFAULT DISCLOSURE GROUP");
                ioStatus("0023");
                throw abend();
            }
        }
        return Zoned.decode(d.substring(16, 22), 2);
    }

    private void updateAccount(String account, BigDecimal totalInt) {
        BigDecimal bal = Zoned.decode(account.substring(12, 24), 2);
        String updated = account.substring(0, 12)
                + Zoned.encode(bal.add(totalInt), 12, 2)
                + account.substring(24, 78)
                + Zoned.encode(BigDecimal.ZERO, 12, 2)   // ACCT-CURR-CYC-CREDIT
                + Zoned.encode(BigDecimal.ZERO, 12, 2)   // ACCT-CURR-CYC-DEBIT
                + account.substring(102);
        accounts.put(account.substring(0, 11), updated);
    }

    private void writeTransaction(String acctId, String card, BigDecimal amount) {
        tranSuffix = (tranSuffix + 1) % 1_000_000;
        String id = parm + String.format("%06d", tranSuffix);
        String ts = timestamp();
        String rec = id
                + "01"
                + "0005"
                + RecordFile.fit("System", 10)
                + RecordFile.fit("Int. for a/c " + acctId, 100)
                + Zoned.encode(amount, 11, 2)
                + "000000000"
                + " ".repeat(50 + 50 + 10)
                + card
                + ts + ts
                + " ".repeat(20);
        transactions.add(rec);
    }

    private String timestamp() {
        LocalDateTime t = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        return String.format("%04d-%02d-%02d-%02d.%02d.%02d.%02d0000",
                t.getYear(), t.getMonthValue(), t.getDayOfMonth(),
                t.getHour(), t.getMinute(), t.getSecond(), t.getNano() / 10_000_000);
    }

    private void ioStatus(String status4) {
        display("FILE STATUS IS: NNNN" + status4);
    }

    private Abend abend() {
        display("ABENDING PROGRAM");
        return new Abend();
    }

    private void display(String line) {
        sysout.print(line + "\n");
    }
}
