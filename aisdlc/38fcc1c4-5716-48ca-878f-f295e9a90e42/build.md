# Build notes — CR-1

Implemented `modernized/cbact04c/` per plan (package `com.v2.carddemo.cbact04c`, which differs from the plan's `com.carddemo.cbact04c`; the stage rules say `com.v2.carddemo`).

**Evidence** (CLI, jar vs golden, `cmp`): TRANSACT, ACCTFILE, SYSOUT byte-identical for both `CBACT04C` and `CBACT04C-after-CBTRN02C`; exit 0.

**Deviations / decisions for review**
- Spec column offsets for ACCTFILE were wrong; corrected from `CVACT01Y.cpy`: cyc-credit 79-90, cyc-debit 91-102, group-id 113-122 (spec said 56/68/102).
- Added optional `DD_ACCTFILE_OUT` so the golden input is not overwritten. Default is in-place rewrite as legacy.
- Open failure for XREF/DISCGRP/ACCT/TCATBALF prints a generic status `NNNN0035`; exact legacy status codes for missing files are not reproduced (not verifiable in harness).
- Open-failure message for DISCGRP reuses legacy line 281 text (`ERROR OPENING DALY REJECTS FILE`), as in the COBOL.

**Not done (Test stage):** JUnit tests (AC4–9), `mvn verify` with tests. Maven needed network once to fetch plugins.
