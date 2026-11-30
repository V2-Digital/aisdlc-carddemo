# CR-1 Intent: INTCALC (`CBACT04C`) rewritten in Java 21

## Problem / outcome

**Problem.** The nightly interest calculation is a COBOL batch job (`app/jcl/INTCALC.jcl`, `app/cbl/CBACT04C.cbl`) that only runs on the mainframe. That blocks the move of batch workloads off the mainframe.

**Outcome.** A plain Java 21 program in `modernized/cbact04c/` that runs in a container. Given the same inputs, it produces the same interest transactions (`TRANSACT`) and the same updated account master (`ACCTFILE`), byte for byte. Legacy behaviour is kept, including the defects listed below. Each defect is pinned by a test so it can be decided on separately.

## What the legacy code does today

Evidence: `legacy/harness/run.sh CBACT04C` was run on stock data, and again with `INPUT_DIR=legacy/golden/CBTRN02C`. Both runs matched their golden scenario byte for byte on all four outputs (`TRANSACT`, `ACCTFILE`, `SYSOUT`, `RC`), with RC 0.

### Invocation

- `STEP15 EXEC PGM=CBACT04C,PARM='2022071800'` (`INTCALC.jcl:22`).
- The PARM arrives as `PARM-DATE X(10)` (`CBACT04C.cbl:176-178`). It is used only as the prefix of the transaction ID and is never validated.

### Files

| DD | Organisation / access | LRECL | Key | Use | Copybook |
|---|---|---|---|---|---|
| `TCATBALF` | KSDS, sequential, INPUT | 50 | acct(11)+type(2)+cat(4), offset 0 | driver, read in key order | `CVTRA01Y` (`cbl:28-32`) |
| `XREFFILE` | KSDS, random, INPUT | 50 | card(16); AIX acct-id(11) at offset 25 | card number for an account | `CVACT03Y` (`cbl:34-39`) |
| `ACCTFILE` | KSDS, random, **I-O** | 300 | acct-id(11) | read, then REWRITE | `CVACT01Y` (`cbl:41-45`) |
| `DISCGRP` | KSDS, random, INPUT | 50 | group(10)+type(2)+cat(4) | interest rate | `CVTRA02Y` (`cbl:47-51`) |
| `TRANSACT` | sequential, OUTPUT (GDG `SYSTRAN(+1)`) | 350 | n/a | interest transactions | `CVTRA05Y` (`cbl:53-56`, `jcl:37-41`) |

Fields this program uses:

- **TCATBAL:** balance `S9(9)V99` at offset 17.
- **DISCGRP:** `DIS-INT-RATE S9(4)V99` at offset 16.
- **ACCOUNT:**
  - `CURR-BAL S9(10)V99` at offset 12
  - `CURR-CYC-CREDIT` at offset 78 and `CURR-CYC-DEBIT` at offset 90 (both `S9(10)V99`)
  - `GROUP-ID X(10)` at offset 112
- **XREF:** `CARD-NUM` at offset 0.

All numbers are zoned decimal with an overpunched sign in the last byte.

Sample inputs: `tcatbal.txt`, `cardxref.txt`, `acctdata.txt` and `discgrp.txt`. Each has 50 records, except `discgrp.txt`, which has 51.

### Processing steps

1. The program opens all five files and abends if any status is not `00` (`cbl:182-186`, `234-323`).
2. It reads TCATBAL sequentially (`cbl:325-348`). Status `10` means EOF; any other non-`00` status abends. Each record is DISPLAYed to SYSOUT (`cbl:193`).
3. **Account break** (`cbl:194-206`). When the account ID changes:
   - If this is not the first account, it rewrites the previous account (step 6).
   - It resets the total interest to 0.
   - It reads ACCOUNT by ID (`cbl:372-391`) and XREF by the alternate key acct-id (`cbl:393-413`). If either is not found, it prints `ACCOUNT NOT FOUND: …` and then abends.
4. **Rate lookup** (`cbl:210-213`, `415-460`). The key is `ACCT-GROUP-ID` + TCATBAL type + TCATBAL category.
   - If the key is missing (status `23`), it prints two lines and retries with group `DEFAULT`.
   - If `DEFAULT` is also missing, it abends.
5. **If the rate is not 0** (`cbl:214-217`):
   - Monthly interest = `(TRAN-CAT-BAL * DIS-INT-RATE) / 1200`, stored in `S9(9)V99` **truncated, not rounded** (`cbl:464-465`). It is added to the account's total (`cbl:467`).
   - The program writes one transaction (`cbl:473-515`):
     - `TRAN-ID` = PARM-DATE + a 6-digit run-wide counter, starting at 000001.
     - type `01`, category `0005`, source `System`.
     - desc `Int. for a/c <ACCT-ID>`, with the rest of the field left as spaces.
     - amount = the monthly interest.
     - merchant id 0; merchant name, city and zip are spaces.
     - card number from XREF.
     - `ORIG-TS` and `PROC-TS` = current date as `YYYY-MM-DD-HH.MM.SS.hh0000` (`cbl:613-626`).
     - the 20-byte FILLER is spaces.
   - `1400-COMPUTE-FEES` is then performed. It is empty (`cbl:518-520`).
   - A transaction is written even when the interest is 0: on stock data, all 50 amounts are `0000000000{`.
6. **Account rewrite** (`cbl:350-370`):
   - `CURR-BAL += total interest`.
   - `CYC-CREDIT` and `CYC-DEBIT` are set to 0.
   - The account is rewritten. Any status other than `00` abends.
7. All files are closed, the end message is DISPLAYed, and the program returns with RC 0 (`cbl:224-232`).
8. **Abend** (`cbl:628-632`): the program prints `ABENDING PROGRAM` and calls `CEE3ABD` with code 999. On z/OS that is U0999; the harness stub exits with 16.

### Observed on the golden data

- **Rates.** Every account's `ACCT-GROUP-ID` is blank, so every lookup falls back to `DEFAULT` (`discgrp.txt:18-27`). The `DEFAULT` rates are:
  - type 01 / cat 0001: 15.00%
  - type 01 / cats 0002-0004: 25.00%
  - types 02 and 03: 0%
- **`CBACT04C-after-CBTRN02C`.** There are 100 TCATBAL records: 50 of type `01/0001` and 50 of type `03/0001`. That gives 50 transactions, because type 03 has a 0% rate.
- **Truncation, shown on account 2.** 2339.97 × 15 / 1200 = 29.2496…, which is written as `0000000292D` (29.24).

## Scope

**In scope**

- A Java 21 Maven project in `modernized/cbact04c/` (JUnit 5 only) that implements steps 1-8.
- It reads and writes the harness's canonical text format: fixed width, LF line endings, overpunch signs. It accepts CRLF on input, the same way the harness does on load.
- PARM date as an argument. A clock that can be injected, so timestamps are reproducible.
- Equivalence tests against both golden scenarios.
- Characterization tests for each defect below.

**Out of scope**

- Fixing any legacy defect.
- Fees (`1400-COMPUTE-FEES`, which is CR-2).
- CBTRN02C.
- Real VSAM/EBCDIC binary I/O.
- Scheduler, JCL or GDG changes.
- Deployment.
- Containerisation beyond the program being runnable from the command line.

## Acceptance criteria

1. `mvn -f modernized/cbact04c test` passes on Java 21, with JUnit 5 and Surefire as the only dependencies.
2. **Stock-data scenario.** The program runs on the stock sample inputs with PARM `2022071800` and clock `2022-07-18 00:00:00.00` UTC. Its `TRANSACT.txt` (50 records) and `ACCTFILE.txt` (50 records) are byte-identical to `legacy/golden/CBACT04C/`.
3. **After-posting scenario.** The same, using ACCTFILE and TCATBALF from `legacy/golden/CBTRN02C/`. The output is byte-identical to `legacy/golden/CBACT04C-after-CBTRN02C/`, including account `00000000050` staying unchanged.
4. **SYSOUT and exit code.** The SYSOUT lines and exit code also match golden: 152 / 302 lines and RC 0. See Q1.
5. **Interest arithmetic.** Interest is truncated toward zero to 2 decimals. A unit test covers this, including negative balances (for example `00000007630}` gives −763.00).
6. **Signed fields.** Zoned overpunch encode/decode round-trips every sign character (`{`, `A`-`I`, `}`, `J`-`R`). Negative zero is written as `{`, which is what COBOL writes for a zero result.
7. **Rate fallback.** A missing group falls back to `DEFAULT`. A missing `DEFAULT` row, account or xref leads to an abend: the abend message, a non-zero exit (16), and no partial success.
8. **Pinned defects.** Each defect in R1-R4 has a characterization test that asserts the legacy behaviour.

## Risks and findings

- **R1 (defect): the last account is never rewritten.** The `ELSE PERFORM 1050-UPDATE-ACCOUNT` at `cbl:219-220` can never run. The `PERFORM UNTIL` loop tests its condition before the body, so it exits as soon as EOF is set.
  - Evidence from `golden/CBACT04C-after-CBTRN02C`:
    - Account 50 is charged 18.77 (TRAN `2022071800000050`).
    - Its ACCTFILE record is identical to `golden/CBTRN02C/ACCTFILE.txt`: the balance is still 1945.87, and the cycle credit and debit are not zeroed.
    - 49 of the 50 records change.
  - The bug is invisible on stock data. It must be preserved.
- **R2 (defect / data).** The group code `A000000000` sits in `ACCT-ADDR-ZIP`, and `ACCT-GROUP-ID` is blank. So every account gets `DEFAULT` rates, and SYSOUT shows `DISCLOSURE GROUP RECORD MISSING` for every record.
- **R3 (defect).** Zero-amount interest transactions are written whenever the rate is not 0 but the balance is 0. Stock data produces 50 of them.
- **R4 (defect).** Interest is truncated, not rounded, and accumulates the truncated monthly amounts (`cbl:464-467`).
  - There is no `ON SIZE ERROR` on the COMPUTE, the ADDs, or the balance update, so high-order digits would be silently truncated on overflow.
  - The Java code must reproduce the modulo truncation to 9 and 10 integer digits.
- **R5 (cosmetic).** The DISCGRP open-error message reads `ERROR OPENING DALY REJECTS FILE` (`cbl:281`). It is a copy-paste error and is kept.
- **R6 (oddity).** Interest transactions are type `01` (purchase) / category `0005`. The empty `1400-COMPUTE-FEES` is performed for every transaction. Both are kept.
- **R7 (risk): XREF alternate key.** If an account has several cards, the first one on the AIX is used. The sample data has no duplicate account IDs, so this is untested. The Java code takes the first in file order, which matches how the harness/BDB stores alternate keys.
- **R8 (risk): format.** Uninitialised WORKING-STORAGE is spaces under the default dialect. Under `-std=ibm` it would be `x'00'`. The golden files use spaces, and Java will use spaces.
- **R9 (risk): ACCTFILE update model.** VSAM is updated in place, and a mid-run abend leaves earlier rewrites committed. Java will write the full updated file. On abend, the prior rewrites are not reproduced. This is acceptable because the rerun procedure restores from backup anyway; see Q3.

## Questions for the approver

1. **Must SYSOUT and the exit code match too?** The CR only asks for TRANSACT and ACCTFILE.
   - *Default: yes.* Match SYSOUT text and RC 0 against golden, since it is cheap and the golden files exist. Abends exit with 16, the same as the harness.
2. **Where should the clock come from?**
   - *Default:* the `CARDDEMO_CURRENT_DATE` env var (`YYYYMMDDHHMMSSss`, UTC) when set, otherwise the system clock in UTC. This mirrors the harness.
3. **On abend, keep the partial ACCTFILE updates?**
   - *Default: no.* Write outputs only when the run succeeds. Exit 16 and leave the input untouched. This is safer, and the golden scenarios do not cover it.
