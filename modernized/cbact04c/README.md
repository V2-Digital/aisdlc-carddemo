# cbact04c — INTCALC (CBACT04C) in Java 21

```sh
mvn -q package
java -jar target/cbact04c.jar --parm 2022071800 --now 2022071800000000 \
  --dd TCATBALF=tcatbal.txt --dd XREFFILE=cardxref.txt --dd ACCTFILE=acctdata.txt:ACCTFILE.out \
  --dd DISCGRP=discgrp.txt --dd TRANSACT=TRANSACT.out
```

Exit 0, or 16 on abend (no output files written). SYSOUT goes to stdout.
Legacy defects D1–D9 are preserved on purpose; see `aisdlc/<run>/spec.md`.
