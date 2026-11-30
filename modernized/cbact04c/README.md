# cbact04c — INTCALC interest calculation in Java 21

Like-for-like port of `app/cbl/CBACT04C.cbl`. Spec: `aisdlc/<run>/spec.md`.

## Run
```sh
mvn -q package -DskipTests
DD_TCATBALF=… DD_XREFFILE=… DD_DISCGRP=… DD_ACCTFILE=… DD_TRANSACT=out/TRANSACT.txt \
  DD_ACCTFILE_OUT=out/ACCTFILE.txt CARDDEMO_CURRENT_DATE=2022071800000000 \
  java -jar target/cbact04c.jar 2022071800
```
- Files are the harness text format (fixed width, LF, overpunch signs).
- `DD_ACCTFILE_OUT` (optional): where the updated account master goes. Default rewrites `DD_ACCTFILE` in place.
- Clock: `CARDDEMO_CURRENT_DATE`, else `COB_CURRENT_DATE` (`YYYYMMDDHHMMSSss`), else UTC.
- DISPLAY output → stdout. Abend → stderr `CEE3ABD: ABEND U0999`, exit 16.

## Preserved legacy defects
D1 last account never rewritten · D2 interest truncated, not rounded · D3 TRAN-ID suffix wraps at 999999 ·
D4 silent high-order truncation on overflow · D5 group id read from blank `ACCT-GROUP-ID`, so always DEFAULT ·
D6 PARM not validated (Java pads/truncates to 10) · D7 fees no-op.
