# cbact04c — INTCALC interest batch in Java 21

Port of `app/cbl/CBACT04C.cbl`; output is byte-identical to `legacy/golden/` (legacy defects R1-R5 preserved).

    mvn -q -f modernized/cbact04c package
    CARDDEMO_CURRENT_DATE=2022071800000000 java -jar modernized/cbact04c/target/cbact04c-1.0.jar 2022071800 <IN_DIR> <OUT_DIR>

- `IN_DIR` needs `TCATBALF.txt XREFFILE.txt ACCTFILE.txt DISCGRP.txt` (stock names: `tcatbal.txt`, `cardxref.txt`, `acctdata.txt`, `discgrp.txt`).
- `OUT_DIR` gets `TRANSACT.txt ACCTFILE.txt SYSOUT.txt RC.txt`. On abend: only `SYSOUT.txt`, `RC.txt` (16).
- `CARDDEMO_CURRENT_DATE` (`YYYYMMDDHHMMSSss`, UTC) freezes the clock; otherwise system UTC.
