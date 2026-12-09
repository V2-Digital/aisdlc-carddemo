package com.v2.carddemo.cbact04c;

import java.math.BigDecimal;

/** Field offsets (0-based) and record builders for the files CBACT04C touches. */
final class Records {
    static final int TCATBAL_LEN = 50;
    static final int XREF_LEN = 50;
    static final int ACCT_LEN = 300;
    static final int DISC_LEN = 50;
    static final int TRAN_LEN = 350;

    static final int ACCT_BAL = 12;
    static final int ACCT_CYC_CREDIT = 78;
    static final int ACCT_CYC_DEBIT = 90;
    static final int ACCT_GROUP = 112;

    static final String ZERO_MONEY12 = "00000000000{";

    private Records() {}

    static String acctId(String rec) { return rec.substring(0, 11); }

    static String tranId(String parm, int suffix) {
        return parm + String.format("%06d", suffix % 1_000_000);
    }

    /** ADD total TO ACCT-CURR-BAL, zero both cycle fields; everything else is copied through. */
    static String updateAccount(String rec, BigDecimal total) {
        BigDecimal bal = Zoned.decode(rec.substring(ACCT_BAL, ACCT_BAL + 12), 2);
        return rec.substring(0, ACCT_BAL)
                + Zoned.encode(bal.add(total), 12, 2)
                + rec.substring(ACCT_BAL + 12, ACCT_CYC_CREDIT)
                + ZERO_MONEY12 + rec.substring(ACCT_CYC_CREDIT + 12, ACCT_CYC_DEBIT)
                + ZERO_MONEY12 + rec.substring(ACCT_CYC_DEBIT + 12);
    }

    static String transaction(String tranId, String acctId, BigDecimal amount, String card, String ts) {
        return tranId + "01" + "0005" + pad("System", 10) + pad("Int. for a/c " + acctId, 100)
                + Zoned.encode(amount, 11, 2) + "000000000" + " ".repeat(110) + card + ts + ts + " ".repeat(20);
    }

    static String pad(String s, int len) {
        return s.length() >= len ? s.substring(0, len) : s + " ".repeat(len - s.length());
    }
}
