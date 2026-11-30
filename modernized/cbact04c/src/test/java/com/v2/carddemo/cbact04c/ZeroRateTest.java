package com.v2.carddemo.cbact04c;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ZeroRateTest {
    @Test
    void zeroRateNoTransactionNoCounterButAccountRewritten(@TempDir Path d) throws IOException {
        Fx fx = new Fx(d).std("00000000001", "00000000002", "00000000003").disc("DEFAULT", "02", "0001", "0.00")
                .tcat("00000000001", "02", "0001", "500.00")
                .tcat("00000000002", "01", "0001", "1200.00")
                .tcat("00000000003", "01", "0001", "0");
        assertEquals(0, fx.run("2022071800"));
        // acct 1: rate 0 -> none; acct 2: 15.00 (suffix 1); acct 3: zero-balance, rate 15 -> amount 0 (suffix 2)
        assertEquals(2, fx.trans.size());
        assertEquals("2022071800000001", fx.trans.get(0).substring(0, 16));
        assertTrue(fx.trans.get(0).contains("Int. for a/c 00000000002"));
        String a1 = fx.accts.get(0);
        assertEquals(Fx.bal(fx.acct.get(0)), Fx.bal(a1)); // total 0 added
        String zero = "00000000000{";
        assertEquals(zero, a1.substring(78, 90));
        assertEquals(zero, a1.substring(90, 102));
        assertNotEquals(zero, fx.acct.get(0).substring(78, 90)); // input had 5.00
    }
}
