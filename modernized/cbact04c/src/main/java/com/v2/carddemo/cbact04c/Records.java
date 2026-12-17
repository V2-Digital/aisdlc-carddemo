package com.v2.carddemo.cbact04c;

import java.math.BigDecimal;

/** Field layouts from CVTRA01Y, CVACT03Y, CVACT01Y, CVTRA02Y, CVTRA05Y. */
final class Records {
    static final int TCATBAL_LEN = 50;
    static final int XREF_LEN = 50;
    static final int ACCT_LEN = 300;
    static final int DISCGRP_LEN = 50;
    static final int TRAN_LEN = 350;

    private Records() {}

    // TRAN-CAT-BAL-RECORD
    static String catAcctId(String r) { return r.substring(0, 11); }
    static String catTypeCd(String r) { return r.substring(11, 13); }
    static String catCd(String r) { return r.substring(13, 17); }
    static BigDecimal catBal(String r) { return Zoned.decode(r.substring(17, 28), 2); }

    // CARD-XREF-RECORD
    static String xrefCard(String r) { return r.substring(0, 16); }
    static String xrefAcct(String r) { return r.substring(25, 36); }

    // ACCOUNT-RECORD
    static String acctId(String r) { return r.substring(0, 11); }
    static BigDecimal acctCurrBal(String r) { return Zoned.decode(r.substring(12, 24), 2); }
    static String acctGroupId(String r) { return r.substring(112, 122); }

    /** Replaces CURR-BAL, zeroes CYC-CREDIT and CYC-DEBIT; every other byte is kept. */
    static String acctUpdate(String r, BigDecimal newBal) {
        String zero = Zoned.encode(BigDecimal.ZERO, 10, 2);
        return r.substring(0, 12) + Zoned.encode(newBal, 10, 2) + r.substring(24, 78)
                + zero + zero + r.substring(102);
    }

    // DIS-GROUP-RECORD
    static BigDecimal disRate(String r) { return Zoned.decode(r.substring(16, 22), 2); }

    static String tran(String id, String card, String acctId, BigDecimal amt, String ts) {
        return RecordFile.pad(id, 16) + "01" + "0005" + RecordFile.pad("System", 10)
                + RecordFile.pad("Int. for a/c " + acctId, 100)
                + Zoned.encode(amt, 9, 2) + "000000000"
                + " ".repeat(50) + " ".repeat(50) + " ".repeat(10)
                + card + ts + ts + " ".repeat(20);
    }
}
