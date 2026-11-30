# CR-1 Spec: `CBACT04C` → Java 21 (behaviour-preserving)

Legacy behaviour, file:line refs and defects: [intent.md](intent.md). This spec fixes the **Java contract**.

## Interface

- **Run:** `java -jar cbact04c.jar <PARM>`, PARM `2022071800` (10 chars).
- **Files:** each DD path comes from env `DD_<NAME>`, the same variables the harness uses. Golden/sample files work as-is.
- **Clock:** `CARDDEMO_CURRENT_DATE`, else `COB_CURRENT_DATE` (16 digits `YYYYMMDDHHMMSSss`), else system UTC. Behind a `Supplier<LocalDateTime>` so tests can inject it.
- **SYSOUT:** DISPLAY lines go to stdout, LF-terminated.
- **Exit codes:** 0 on success. On abend, write `CEE3ABD: ABEND U0999` to stderr and exit 16.
- **Text format:**
  - Input: one record per line. Strip CR. Right-pad with spaces to LRECL (`cardxref.txt` has 36-byte lines, padded to 50).
  - Output: exactly LRECL bytes per line, LF.

## Files and fields used

| DD | Copybook | LRECL | Mode | Fields read/written (1-based col, len, PIC → Java) |
|---|---|---|---|---|
| `TCATBALF` | `app/cpy/CVTRA01Y.cpy` | 50 | read seq | acct 1/11 9(11) → String; type 12/2 X; cat 13/4 9(4); bal 18/11 S9(9)V99 → BigDecimal |
| `XREFFILE` | `app/cpy/CVACT03Y.cpy` | 50 | map by acct 26/11 | card 1/16 X(16) |
| `DISCGRP` | `app/cpy/CVTRA02Y.cpy` | 50 | map by cols 1-16 | group 1/10, type 11/2, cat 13/4; rate 17/6 S9(4)V99 |
| `ACCTFILE` | `app/cpy/CVACT01Y.cpy` | 300 | load all, rewrite | id 1/11; curr-bal 13/12 S9(10)V99; cyc-credit 56/12, cyc-debit 68/12 S9(10)V99; group-id 102/10 X |
| `TRANSACT` | `app/cpy/CVTRA05Y.cpy` | 350 | write new | every field, see R6 |

- **ACCTFILE output:** records in input key order, ascending acct. All untouched bytes are copied through verbatim.
- **Zoned-decimal codec:**
  - Last digit carries the sign: `{A-I` = +0..9, `}J-R` = −0..9.
  - Positive values, including zero, write `{`/`A-I`.
  - A negative zero result writes `{`, as COBOL normalises it.

## Processing rules (in order)

- **R1.** Open all files. If any file is missing or unreadable, print `ERROR OPENING <X> FILE` + `FILE STATUS IS: NNNN00nn` + `ABENDING PROGRAM`, then exit 16. Text as in `CBACT04C.cbl:234-323`.
- **R2.** Print `START OF EXECUTION OF PROGRAM CBACT04C`. Then, for each TCATBALF record in file order (= key order), print the raw 50-byte record.
- **R3. Account break.** When acct ≠ last acct:
  1. If this is not the first account, run *update(prev)* (R7).
  2. Reset total to 0.
  3. Look up the account. If missing, print `ACCOUNT NOT FOUND: <id>`, `ERROR READING ACCOUNT FILE`, `FILE STATUS IS: NNNN0023`, `ABENDING PROGRAM`, then exit 16.
  4. Look up the xref by acct. If missing, the same pattern applies with the `XREF FILE` text.
- **R4. Rate lookup:** key = (ACCT-GROUP-ID raw 10 bytes, type, cat).
  - **Miss:** print `DISCLOSURE GROUP RECORD MISSING` and `TRY WITH DEFAULT GROUP CODE`, then retry with `DEFAULT   ` (padded to 10).
  - **DEFAULT also missing:** print `ERROR READING DEFAULT DISCLOSURE GROUP`, `FILE STATUS IS: NNNN0023`, `ABENDING PROGRAM`, then exit 16.
- **R5. Interest:** applies only if rate ≠ 0.
  - `monthly = trunc2(bal × rate / 1200)`. Truncation is **toward zero** (`RoundingMode.DOWN`) on the exact product.
  - Then truncate the magnitude mod 10^9 (S9(9)V99).
  - Then `total = (total + monthly)` with the magnitude mod 10^9.
- **R6. Transaction:**
  - `suffix = (suffix + 1) mod 1_000_000`.
  - **Record layout:**

    | Field | Value |
    |---|---|
    | TRAN-ID | PARM(10) + suffix(6, zero-padded) |
    | Type / cat | `01`, `0005` |
    | Source | `System` padded to 10 |
    | Desc | `Int. for a/c ` + acct-id raw 11, padded to 100 |
    | Amount | S9(9)V99 zoned |
    | Merchant id | `000000000` |
    | Merchant name / city / zip | spaces 50 / 50 / 10 |
    | Card | xref card 16 |
    | Orig-ts / proc-ts | `YYYY-MM-DD-HH.MM.SS.hh0000`, each 26 |
    | FILLER | 20 spaces |

  - The clock is read once per transaction, as legacy does.
- **R7. *update(acct)*:**
  - `curr-bal = (curr-bal + total)` with the magnitude mod 10^10.
  - cyc-credit = cyc-debit = 0.
  - Store the result. This runs even when total = 0.
- **R8. EOF:**
  - Do **not** run *update* for the last account (D1).
  - Print `END OF EXECUTION OF PROGRAM CBACT04C`.
  - Write ACCTFILE and TRANSACT, then exit 0.
  - If TCATBALF is empty, nothing is updated, both start/end lines still print, and TRANSACT is empty.

## Preserved defects (one line each; fix later, deliberately)

- **D1:** The last account in TCATBALF is never rewritten. Its interest transaction is still written.
- **D2:** Interest is truncated toward zero, never rounded.
- **D3:** The TRAN-ID suffix wraps 999999 → 000000, which can produce duplicate IDs.
- **D4:** Overflow of monthly/total (S9(9)V99) and curr-bal (S9(10)V99) silently drops the high-order digits.
- **D5:** The group lookup uses `ACCT-GROUP-ID`, which is blank in the data, so the lookup always falls back to DEFAULT.
- **D6:** PARM is not validated. Java uses the first 10 chars, right-padded with spaces if shorter.
  - A short PARM gives garbage on the mainframe. Java substitutes spaces instead, a documented divergence that can't be compared against the harness.
- **D7:** Fees (`1400`) are a no-op.

## Edge cases

- **Negative balance:** gives negative interest, truncated toward zero (−1.239 → −1.23), with sign overpunch `J-R`/`}`.
- **Multiple categories for one account:** totals accumulate, and there is one rewrite at the next break.
- **Rate 0:** no transaction and no suffix increment, but the account is still updated at the break (R7).
- **Unsorted TCATBALF:** not re-sorted. The break logic runs on file order, as sequential KSDS order would, and the input is assumed to be sorted.

## Acceptance tests (→ intent AC)

| Test | AC |
|---|---|
| `GoldenEquivalenceTest.stock`: stock inputs, PARM `2022071800`, clock `2022071800000000`. TRANSACT/ACCTFILE/SYSOUT bytes = `legacy/golden/CBACT04C/`, RC 0 | 1, 3, 9 |
| `GoldenEquivalenceTest.afterPosting`: ACCTFILE/TCATBALF from `legacy/golden/CBTRN02C/`. Bytes = `legacy/golden/CBACT04C-after-CBTRN02C/`, 302 SYSOUT lines | 2, 3 |
| `InterestTest.truncatesNotRounds`: a balance where half-up rounding differs, e.g. bal 0.40 × 15 / 1200 = 0.005 → 0.00 (half-up would give 0.01), and a negative case | 4 |
| `DefectTest.lastAccountNotWritten`: in scenario 2, acct `00000000050` bal stays `00000019458G` and TRAN `2022071800000050` amount is `0000000187G` | 5 |
| `RateLookupTest`: a group miss gives the two lines + DEFAULT rate. A missing DEFAULT gives exit 16 + the error lines | 6 |
| `AbendTest`: missing acct / missing xref gives exit 16 + legacy SYSOUT lines | 7 |
| `ZeroRateTest`: no TRANSACT record, suffix not consumed, account cycle fields zeroed at the break | 8 |
| `DefectTest`: suffix wrap (D3), balance overflow (D4), codec round-trip of `{`/`}` | D3, D4 |
| `mvn -q verify`; `git diff --exit-code legacy/golden legacy/harness` | 10 |
