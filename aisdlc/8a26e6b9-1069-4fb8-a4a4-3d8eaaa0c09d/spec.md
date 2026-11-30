# CR-1 Spec: `CBACT04C` in Java 21 (behaviour-preserving)

Legacy behaviour, line refs and defects: [intent.md](intent.md). This spec pins down what Java must do **exactly**.

## Interface

`java -jar cbact04c.jar --input-dir D --output-dir O --parm 2022071800 [--clock 2022071800000000]`

- Inputs: `D/<DD>.txt`. Outputs: `O/TRANSACT.txt`, `O/ACCTFILE.txt`, and `O/SYSOUT.txt` (stdout is also written to `O/SYSOUT.txt`). The exit code is the RC.
- `--parm` is used as exactly 10 bytes: shorter values are padded with spaces, longer ones truncated (F5).
- `--clock` uses the harness's `COB_CURRENT_DATE` form `YYYYMMDDHHMMSSss`. It is frozen for the whole run, matching the harness. Default: the system clock in UTC.

## Files (canonical text: one record per line, LF)

**Reading.** Strip a trailing `\r`, then right-pad with spaces or truncate to LRECL. Real data needs both: `cardxref.txt` lines are 36 bytes, and 49 of 50 `tcatbal.txt` lines end in CR. Golden SYSOUT shows 50-byte records with no CR.

| DD | Copybook | LRECL | Fields used (1-based pos, len, PIC → Java) |
|---|---|---|---|
| `TCATBALF` in | `app/cpy/CVTRA01Y.cpy` | 50 | acct 1,11 `9(11)`→String; type 12,2 `X`; cat 14,4 `9(4)`; bal 18,11 `S9(9)V99`→BigDecimal |
| `XREFFILE` in | `app/cpy/CVACT03Y.cpy` | 50 | card 1,16 `X`; acct 26,11 `9(11)` (alternate key; first match in card-number order) |
| `DISCGRP` in | `app/cpy/CVTRA02Y.cpy` | 50 | key 1,16 = group 10 + type 2 + cat 4; rate 17,6 `S9(4)V99`→BigDecimal |
| `ACCTFILE` I-O | `app/cpy/CVACT01Y.cpy` | 300 | id 1,11; group 105,10; bal 13,12 `S9(10)V99`; cyc credit 71,12; cyc debit 83,12 |
| `TRANSACT` out | `app/cpy/CVTRA05Y.cpy` | 350 | all fields (see rule 6) |

- **ACCTFILE.** Load it into a map ordered by key. Write it out in key order. All bytes other than the 3 updated fields pass through unchanged.
- **Zoned decimals.** The last digit carries the sign: `{`/`A-I` = +0..9, `}`/`J-R` = -0..9 (`-fsign=EBCDIC`). Writing always produces `{`-style for ≥ 0 and `}`-style for < 0. The sign of a negative zero is open (see plan risk R1).

## Processing rules (in order)

1. SYSOUT `START OF EXECUTION OF PROGRAM CBACT04C`. Load the inputs (open errors: see Errors).
2. For each TCATBAL record, in file order: increment the record count, then SYSOUT the raw 50-byte record.
3. If acct ≠ last acct:
   - If this is not the first record, **update** the previous account (rule 7).
   - Set total = 0 and last = acct.
   - Read the account (not found → error path A), then the xref by acct (not found → error path X).
4. **Rate.** Look up the key (account group id + type + cat). If it is missing, print `DISCLOSURE GROUP RECORD MISSING` and `TRY WITH DEFAULT GROUP CODE`, then retry with group `DEFAULT` padded to 10. A second miss → error path D.
5. If rate ≠ 0:
   - Interest = `bal × rate / 1200`, computed exactly and **truncated toward zero** to 2 dp, then reduced modulo 10⁹ on the integer part (`S9(9)V99`).
   - total = (total + interest) mod 10⁹.
   - Write a TRANSACT record (rule 6), even when the interest is 0.00.
6. **TRANSACT record.**
   - suffix = (suffix + 1) mod 10⁶.
   - ID = parm(10) + suffix as 6 digits.
   - Type `01`, cat `0005`, source `System` padded to 10.
   - Desc `Int. for a/c ` + acct id (11), padded to 100.
   - Amount `S9(9)V99`. Merchant id `000000000`. Merchant name, city and zip are spaces.
   - Card = xref card number.
   - Orig and proc ts = `YYYY-MM-DD-HH.MM.SS.hh0000` from the clock.
   - Filler: 20 spaces.
7. **Update** (`1050`): bal = (bal + total) mod 10¹⁰ (`S9(10)V99`). Cycle credit and cycle debit = `+0` (`00000000000{`). Store the result in the map.
8. At EOF, **no update is made for the last account (D1)**. Write the outputs. SYSOUT `END OF EXECUTION OF PROGRAM CBACT04C`. RC 0.

## Errors (SYSOUT lines in order, then RC 16)

| Path | Lines |
|---|---|
| A: account not found | `ACCOUNT NOT FOUND: <acct>`, `ERROR READING ACCOUNT FILE`, `FILE STATUS IS: NNNN0023`, `ABENDING PROGRAM` |
| X: xref not found | `ACCOUNT NOT FOUND: <acct>`, `ERROR READING XREF FILE`, `FILE STATUS IS: NNNN0023`, `ABENDING PROGRAM` |
| D: no DEFAULT rate | (2 MISSING lines from rule 4), `ERROR READING DEFAULT DISCLOSURE GROUP`, `FILE STATUS IS: NNNN0023`, `ABENDING PROGRAM` |
| Open / missing file | the program's open message for that DD (DISCGRP says `ERROR OPENING DALY REJECTS FILE`, F4), `FILE STATUS IS: NNNN0035`, `ABENDING PROGRAM` |

- `CEE3ABD: ABEND U0999` goes to stderr, matching the harness stub.
- On abend, TRANSACT keeps the records written so far, and ACCTFILE keeps the rewrites done so far. The legacy test confirms this (plan R2).

## Edge cases

| Case | Handling |
|---|---|
| Empty TCATBALF | No updates, no TRANSACT records, RC 0 |
| Rate 0 (e.g. DEFAULT type 03) | No transaction. The account is still updated (cycle totals reset) |
| Negative balance or rate | Interest truncates toward zero (e.g. -0.005 → 0.00) |
| Group-specific rate present (`A000000000`, `ZEROAPR`) | Used directly, no MISSING lines (never hit by golden, F1) |
| Suffix > 999999 | Wraps to 000000, so IDs repeat (F2) |
| Balance or total overflow | High-order digits are silently dropped (F2) |

## Preserved defects (fix later, deliberately)

- **D1.** The last account in TCATBALF is never rewritten.
- **D2.** Interest truncates instead of rounding.
- **D3.** Fees (`1400`) are not implemented (CR-2).
- **F2.** The tran-id suffix wraps, and amount overflow is silent.
- **F4.** Misleading messages: DISCGRP open → `DALY REJECTS`, xref miss → `ACCOUNT NOT FOUND`.
- **F5.** `PARM-LENGTH` is ignored.

## Acceptance tests → intent criteria

| Test | AC |
|---|---|
| `mvn -q verify` (JUnit 5 + Surefire only) | 1 |
| `GoldenEquivalenceTest.stock`: TRANSACT, ACCTFILE and SYSOUT byte-equal; RC 0 | 2, 4 |
| `GoldenEquivalenceTest.afterCbtrn02c` (inputs from `golden/CBTRN02C`) | 3, 4 |
| `InterestTest.truncates`: 1164.87 × 15.00 → 14.56; negative → toward zero | 5 |
| `RateLookupTest`: group hit, DEFAULT fallback + 2 lines, DEFAULT miss → RC 16 | 6 |
| `ZeroRateTest`: no transaction, account still updated | 7 |
| `LastAccountDefectTest`: the final account is byte-identical to its input | 8 |
| `TransactionFormatTest`: ID sequence across accounts, timestamp format, spaces, wrap at 10⁶ | 9 |
| `ErrorPathTest`: paths A, X, D and a missing file → exact lines, RC 16 | 10 |
| `ZonedTest`: decode and encode all overpunch digits, `{` for +0, overflow modulo | risk |
