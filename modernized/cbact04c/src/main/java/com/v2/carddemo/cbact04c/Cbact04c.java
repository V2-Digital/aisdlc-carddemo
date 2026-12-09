package com.v2.carddemo.cbact04c;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Java 21 port of CBACT04C (INTCALC interest calculation). Behaviour-preserving, defects included. */
public final class Cbact04c {
    private static final BigDecimal TWELVE_HUNDRED = BigDecimal.valueOf(1200);

    /** Raised where the COBOL performs 9999-ABEND-PROGRAM. */
    static final class AbendException extends RuntimeException {
        AbendException() { super("ABENDING PROGRAM"); }
    }

    private final String parm;
    private final Path in;
    private final Path out;
    private final Clock clock;
    private final List<String> sysout = new ArrayList<>();
    private final List<String> transact = new ArrayList<>();
    private final Map<String, String> accounts = new LinkedHashMap<>();

    public Cbact04c(String parm, Path in, Path out, Clock clock) {
        this.parm = Records.pad(parm, 10);
        this.in = in;
        this.out = out;
        this.clock = clock;
    }

    /** Runs the job and returns the exit code (0 normal, 16 abend). */
    public int run() throws IOException {
        int rc = 0;
        try {
            process();
        } catch (AbendException e) {
            display("ABENDING PROGRAM");
            rc = 16;
        }
        Files.createDirectories(out);
        write("TRANSACT.txt", transact);
        write("ACCTFILE.txt", new ArrayList<>(accounts.values()));
        write("SYSOUT.txt", sysout);
        return rc;
    }

    private void process() {
        display("START OF EXECUTION OF PROGRAM CBACT04C");
        List<String> tcatbal = load("TCATBALF", Records.TCATBAL_LEN, "ERROR OPENING TRANSACTION CATEGORY BALANCE");
        Map<String, String> xref = new LinkedHashMap<>();
        for (String r : load("XREFFILE", Records.XREF_LEN, "ERROR OPENING CROSS REF FILE")) {
            xref.putIfAbsent(r.substring(25, 36), r.substring(0, 16)); // first card per account (R6)
        }
        Map<String, String> disc = new LinkedHashMap<>();
        for (String r : load("DISCGRP", Records.DISC_LEN, "ERROR OPENING DALY REJECTS FILE")) {
            disc.put(r.substring(0, 16), r);
        }
        for (String r : load("ACCTFILE", Records.ACCT_LEN, "ERROR OPENING ACCOUNT MASTER FILE")) {
            accounts.put(Records.acctId(r), r);
        }

        String lastAcct = "";
        boolean first = true;
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        String acctRec = null;
        String card = null;
        int suffix = 0;

        for (String rec : tcatbal) {
            display(rec);
            String acct = rec.substring(0, 11);
            if (!acct.equals(lastAcct)) {
                if (!first) {
                    updateAccount(acctRec, total);
                }
                first = false;
                total = BigDecimal.ZERO.setScale(2);
                lastAcct = acct;
                acctRec = accounts.get(acct);
                if (acctRec == null) {
                    notFound(acct, "ERROR READING ACCOUNT FILE");
                }
                card = xref.get(acct);
                if (card == null) {
                    notFound(acct, "ERROR READING XREF FILE");
                }
            }
            String group = acctRec.substring(Records.ACCT_GROUP, Records.ACCT_GROUP + 10);
            String typeCat = rec.substring(11, 17);
            String rate = disc.get(group + typeCat);
            if (rate == null) {
                display("DISCLOSURE GROUP RECORD MISSING");
                display("TRY WITH DEFAULT GROUP CODE");
                rate = disc.get("DEFAULT   " + typeCat);
                if (rate == null) {
                    display("ERROR READING DEFAULT DISCLOSURE GROUP");
                    display("FILE STATUS IS: NNNN0023");
                    throw new AbendException();
                }
            }
            BigDecimal intRate = Zoned.decode(rate.substring(16, 22), 2);
            if (intRate.signum() != 0) {
                BigDecimal bal = Zoned.decode(rec.substring(17, 28), 2);
                // COMPUTE without ROUNDED: truncate toward zero (R2); no SIZE ERROR: drop high-order digits
                BigDecimal monthly = Zoned.fit(
                        bal.multiply(intRate).divide(TWELVE_HUNDRED, 2, RoundingMode.DOWN), 11, 2);
                total = Zoned.fit(total.add(monthly), 11, 2);
                suffix++;
                transact.add(Records.transaction(Records.tranId(parm, suffix),
                        acctRec.substring(0, 11), monthly, card, timestamp()));
            }
        }
        // R1: the last account is never updated (the COBOL loop ends before its 1050 branch runs)
        display("END OF EXECUTION OF PROGRAM CBACT04C");
    }

    private void updateAccount(String acctRec, BigDecimal total) {
        accounts.put(Records.acctId(acctRec), Records.updateAccount(acctRec, total));
    }

    private void notFound(String acct, String message) {
        display("ACCOUNT NOT FOUND: " + acct);
        display(message);
        display("FILE STATUS IS: NNNN0023");
        throw new AbendException();
    }

    private String timestamp() {
        ZonedDateTime t = ZonedDateTime.now(clock.withZone(ZoneOffset.UTC));
        return String.format("%04d-%02d-%02d-%02d.%02d.%02d.%02d0000", t.getYear(), t.getMonthValue(),
                t.getDayOfMonth(), t.getHour(), t.getMinute(), t.getSecond(), t.getNano() / 10_000_000);
    }

    private List<String> load(String dd, int lrecl, String openError) {
        try {
            List<String> recs = new ArrayList<>();
            for (String line : Files.readString(in.resolve(dd + ".txt"), StandardCharsets.ISO_8859_1).split("\n", -1)) {
                if (line.endsWith("\r")) {
                    line = line.substring(0, line.length() - 1);
                }
                if (!line.isEmpty()) {
                    recs.add(Records.pad(line, lrecl));
                }
            }
            return recs;
        } catch (IOException e) {
            display(openError);
            display("FILE STATUS IS: NNNN0035");
            throw new AbendException();
        }
    }

    private void write(String name, List<String> lines) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            sb.append(l).append('\n');
        }
        Files.writeString(out.resolve(name), sb, StandardCharsets.ISO_8859_1);
    }

    private void display(String s) {
        sysout.add(s);
    }
}
