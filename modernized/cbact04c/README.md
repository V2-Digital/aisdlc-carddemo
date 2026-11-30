# cbact04c: INTCALC interest batch in Java 21

Like-for-like rewrite of `app/cbl/CBACT04C.cbl`. Reads and writes the harness's canonical text files.

```sh
mvn -q verify
java -jar target/cbact04c.jar --input-dir D --output-dir O --parm 2022071800 [--clock 2022071800000000]
```

Inputs `D/{TCATBALF,XREFFILE,DISCGRP,ACCTFILE}.txt`. Outputs `O/{TRANSACT,ACCTFILE,SYSOUT}.txt`. Exit code is the COBOL RC (0, or 16 on abend).

Preserved legacy defects (not fixed here):
- D1: the last account in TCATBALF is never rewritten.
- D2: interest truncates instead of rounding.
- D3: fees (`1400`) are not implemented (CR-2).
- F2: the tran-id suffix wraps at 10^6 and amounts overflow silently.
- F4: misleading messages (`DALY REJECTS`, `ACCOUNT NOT FOUND` on an xref miss).
