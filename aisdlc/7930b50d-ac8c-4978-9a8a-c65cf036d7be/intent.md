# CR-1 Intent — INTCALC (`CBACT04C`) to Java 21

## Problem / outcome

**Problem.** The nightly interest calculation (job `INTCALC`, program `CBACT04C`) runs only as COBOL on the
mainframe, which blocks moving card batch workloads off the mainframe.

**Outcome.** A plain Java 21 program in `modernized/cbact04c/` that runs in a container. For the same
inputs it writes the same interest transactions (`TRANSACT`) and the same updated account master
(`ACCTFILE`), byte for byte. Legacy behaviour is kept, including its defects, and each defect is pinned
by a test.

## What the legacy code does today

Job `app/jcl/INTCALC.jcl:22` runs `EXEC PGM=CBACT04C,PARM='2022071800'`. The PARM is the run date and is used as the transaction-ID prefix.

### Files (DD names from `INTCALC.jcl:27-42`, layouts from `app/cpy`)

| DD | Org / access | LRECL | Key | Copybook | Use |
|---|---|---|---|---|---|
| `TCATBALF` | KSDS, sequential, INPUT | 50 | acct(11)+type(2)+cat(4), offset 0 | `CVTRA01Y` | driver, read in key order (`CBACT04C.cbl:28-32`) |
| `XREFFILE` (+ `XREFFIL1` AIX path) | KSDS, random, INPUT | 50 | card(16); **alt key** acct(11) @25 | `CVACT03Y` | card number for an account (`:34-39`) |
| `ACCTFILE` | KSDS, random, **I-O** | 300 | acct(11) | `CVACT01Y` | read, then REWRITE (`:41-45`) |
| `DISCGRP` | KSDS, random, INPUT | 50 | group(10)+type(2)+cat(4) | `CVTRA02Y` | interest rate (`:47-51`) |
| `TRANSACT` | sequential, OUTPUT, RECFM=F | 350 | — | `CVTRA05Y` | new interest transactions (`:53-56`) |

Numeric fields are zoned decimal with overpunch signs: `TRAN-CAT-BAL` S9(9)V99, `DIS-INT-RATE` S9(4)V99,
`ACCT-CURR-BAL`/`CYC-CREDIT`/`CYC-DEBIT` S9(10)V99, `TRAN-AMT` S9(9)V99.

### Processing steps

1. Open all five files. If any open does not return status `00`, the program displays an error and abends
   (`:234-323`).
2. Read `TCATBALF` sequentially. For each record it adds 1 to the record count and DISPLAYs the 50-byte record (`:190-193`).
3. **Account break** (`:194-206`). When `TRANCAT-ACCT-ID` differs from the previous account:
   - for every account except the first, it rewrites the previous account (`1050-UPDATE-ACCOUNT`);
   - it resets `WS-TOTAL-INT` to 0;
   - it reads `ACCTFILE` by account ID (`:372-391`) and reads `XREFFILE` by the **alternate key** account ID
     (`:393-413`). Either read not returning `00` means an abend.
4. **Rate lookup** (`1200-GET-INTEREST-RATE`, `:415-460`). The key is `ACCT-GROUP-ID` + `TRANCAT-TYPE-CD` + `TRANCAT-CD`.
   - Status `23` (not found): it DISPLAYs `DISCLOSURE GROUP RECORD MISSING` / `TRY WITH DEFAULT GROUP CODE`,
     then retries with group `DEFAULT`. If the retry does not return `00`, it abends.
   - Any other non-`00` status means an abend.
5. If the rate is not zero (`:214-217`):
   - **Interest** (`:464-465`): `WS-MONTHLY-INT = (TRAN-CAT-BAL * DIS-INT-RATE) / 1200`. There is no `ROUNDED`,
     so the result is **truncated** to 2 decimals. This is confirmed on golden data: truncation matches 50/50
     amounts, half-up rounding matches only 22/50.
   - It adds the interest to `WS-TOTAL-INT` (`:467`) and writes one transaction (`1300-B-WRITE-TX`, `:473-515`):
     - `TRAN-ID` = PARM date (10) + `WS-TRANID-SUFFIX` 9(6). The suffix is a run-wide counter starting at 000001.
     - type `01`, cat `0005`, source `System`.
     - desc `Int. for a/c ` + `ACCT-ID`, padded with spaces.
     - amount = monthly interest; merchant id 0; merchant name/city/zip spaces.
     - card = `XREF-CARD-NUM`.
     - orig and proc timestamps = `CURRENT-DATE` formatted `YYYY-MM-DD-HH.MM.SS.hh0000` (`:613-626`).
     - the 20-byte filler stays spaces (never initialised).
   - It then performs `1400-COMPUTE-FEES`, which is empty (`:518-520`).
6. **Account update** (`1050`, `:350-370`): `ACCT-CURR-BAL += WS-TOTAL-INT`, `CYC-CREDIT = 0`,
   `CYC-DEBIT = 0`, then REWRITE. The rest of the 300 bytes is unchanged. This runs even when the total
   interest is 0.
7. At EOF it closes all files, DISPLAYs `END OF EXECUTION…`, and GOBACK with RC 0. An abend goes through
   `CEE3ABD` with code 999; the harness exits 16.

### Observed behaviour (harness run, PARM `2022071800`, clock frozen 2022-07-18 00:00)

- **Stock data** (`legacy/golden/CBACT04C`): my run is byte-identical to golden. It reads 50 TCATBAL records
  (all type 01 / cat 0001, all balances zero) and writes 50 zero-amount transactions. `ACCTFILE` is identical to
  `acctdata.txt`. SYSOUT has 152 lines. RC 0.
- **After CBTRN02C** (`legacy/golden/CBACT04C-after-CBTRN02C`): it reads 100 TCATBAL records (types 01 and 03).
  Type 03 / cat 0001 has a `DEFAULT` rate of 0, so it writes only 50 transactions, all at the 15% rate.
  49 of the 50 accounts are updated. SYSOUT has 302 lines. RC 0.
- Every rate lookup misses and falls back to `DEFAULT`, because `ACCT-GROUP-ID` is blank in the sample data
  (see R3).

## Scope

**In**
- Java 21 / Maven / JUnit 5 rewrite in `modernized/cbact04c/`. It reads and writes the harness's canonical text
  form: fixed width, LF line endings, overpunch signs, KSDS files unloaded in key order.
- The same inputs as the program today (TCATBALF, XREFFILE, ACCTFILE, DISCGRP), PARM date, and an injectable
  clock for the timestamps.
- Outputs: TRANSACT and the updated ACCTFILE. The same SYSOUT lines and RC are on by default (see Q1).
- Equivalence tests against both golden scenarios, plus characterization tests for the defects listed below.

**Out**
- Fixing any legacy defect (R1–R5).
- Fee logic (`1400-COMPUTE-FEES`, CR-2).
- CBTRN02C. Changes to JCL or scheduler.
- Real VSAM/EBCDIC binary I/O. Packaging the container image (Deploy stage).

## Acceptance criteria

1. `mvn -q verify` in `modernized/cbact04c/` passes on Java 21, with JUnit 5 as the only dependency.
2. Scenario `CBACT04C` (stock inputs, PARM `2022071800`, clock `2022-07-18 00:00:00.00`): the Java
   `TRANSACT.txt` (50 records × 350) and `ACCTFILE.txt` (50 × 300) are byte-identical to `legacy/golden/CBACT04C/`.
3. Scenario `CBACT04C-after-CBTRN02C` (ACCTFILE and TCATBALF from `legacy/golden/CBTRN02C/`, other inputs stock):
   `TRANSACT.txt` and `ACCTFILE.txt` are byte-identical to `legacy/golden/CBACT04C-after-CBTRN02C/`.
4. On both scenarios, SYSOUT lines and the exit code match golden `SYSOUT.txt` / `RC.txt` (152 lines / 0 and
   302 lines / 0). This AC depends on Q1.
5. Interest is truncated, not rounded. A unit test pins at least one golden case where half-up rounding would
   differ.
6. A characterization test pins R1: account `00000000050` in the after-CBTRN02C output is unchanged from its
   input, even though transaction `2022071800000050` charges it 18.77.
7. Characterization tests pin the following:
   - a fallback to `DEFAULT` when the group is missing;
   - no transaction when the rate is 0, while the account is still rewritten with cycle fields zeroed;
   - the transaction-ID suffix runs across accounts;
   - TRAN-DESC and filler padding are spaces.
8. Error paths: a missing account, a missing xref, or a missing `DEFAULT` rate ends the run with a non-zero exit
   code (16, matching the harness) and `ABENDING PROGRAM` on SYSOUT.
9. `legacy/harness/golden.sh --check` still passes. Nothing under `legacy/golden/`, `legacy/harness/` or
   `.github/` changes.

## Risks and findings

| # | Finding | Evidence | Treatment |
|---|---|---|---|
| R1 | **Last account never updated.** After EOF the loop exits before the `ELSE PERFORM 1050` branch can run, so the last account's interest is lost and its cycle fields are not zeroed. | `CBACT04C.cbl:188-221`. Golden after-CBTRN02C: acct 50 stays at `00000019458G` (1945.87) with cycle credit/debit 1501.75 / -47.88, but TRANSACT charges `0000000187G` (18.77). | Preserve and pin (AC 6). Raise for a separate fix decision. |
| R2 | **Interest is truncated, not rounded**: no `ROUNDED` on the COMPUTE. It systematically under-charges by up to 0.01 per category. | `:464-465`. Truncation matches 50/50 golden amounts, half-up matches 22/50. | Preserve (AC 5). Flag. |
| R3 | **Group lookup always misses on sample data.** The `A000000000` value sits in `ACCT-ADDR-ZIP` and `ACCT-GROUP-ID` is blank, so every account gets `DEFAULT` rates. | `acctdata.txt` cols 102-111. 100/100 `DISCLOSURE GROUP RECORD MISSING` in SYSOUT. | Data issue, not code. Preserve. The Java must still do the real lookup first. |
| R4 | Fees are never computed (`1400-COMPUTE-FEES` is empty). | `:518-520` | Out of scope (CR-2). |
| R5 | Minor defects. The DISCGRP open error message says `DALY REJECTS FILE` (`:281`). `ADD WS-TOTAL-INT TO ACCT-CURR-BAL` has no `ON SIZE ERROR`, so high-order digits would be silently truncated on overflow (`:352`). Negative category balances produce negative interest (credits). | code reading | Preserve. Pin the message text and the truncation in unit tests. |
| R6 | **XREF alternate key is non-unique** (`NONUNIQUEKEY`, `app/jcl/XREFFILE.jcl:75`). For an account with several cards, the card on the transaction is the first one in alternate-key (insertion) order. The sample data has no duplicate accounts, so the golden scenarios cannot prove this. | `cut -c26-36 cardxref.txt \| sort \| uniq -d` returns nothing | Java returns the first xref record per account in file order. Documented as an untested-by-golden assumption. |
| R7 | **Timestamps come from the wall clock.** The format keeps only hundredths, followed by `0000`. Byte-identity holds only with a frozen clock. | `:613-626`; README "Determinism" | Inject the clock and default it to system time. Tests use 2022-07-18 00:00. |
| R8 | Only the "happy" paths are covered by golden data. Abend paths (I/O errors, missing account/xref) are known only from code reading. | — | Unit tests (AC 8). |

## Questions for the approver

1. **Should SYSOUT and the RC also match?** The CR only requires TRANSACT and ACCTFILE. *Default: yes.* Matching
   the DISPLAY lines and the exit code (0 normal, 16 abend) is cheap and lets operations keep their log checks.
2. **Exit code on abend.** On the mainframe an abend is `U0999`, but the harness exits 16. *Default: exit 16
   and print `ABENDING PROGRAM`, the same as the harness.*
3. **Defect follow-ups.** R1 (last account) and R2 (truncation) affect customer balances in production.
   *Default: preserve them in CR-1 and open separate change requests for business sign-off.*
