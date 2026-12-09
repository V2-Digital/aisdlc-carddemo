# CR-1 Spec — `CBACT04C` in Java 21 (behaviour-preserving)

Legacy behaviour, files and defects are described in [intent.md](intent.md). This spec fixes only what the Java must do.
Q1–Q3 are taken at their defaults: SYSOUT and RC match, abend = exit 16, defects are preserved.

## Interface

`java -jar cbact04c.jar <PARM> <IN_DIR> <OUT_DIR> [--now=YYYYMMDDHHMMSSss]`
- `PARM` is the 10-character run date (`2022071800`). `--now` defaults to the system clock in UTC (R7).
- It reads `<IN_DIR>/{TCATBALF,XREFFILE,ACCTFILE,DISCGRP}.txt`. Records are lines, CR is stripped, and short
  lines are right-padded with spaces to LRECL (cardxref lines are 36 bytes).
- It writes `<OUT_DIR>/TRANSACT.txt`, `ACCTFILE.txt` and `SYSOUT.txt`, and exits with the RC.
  Encoding is ISO-8859-1 (1 char = 1 byte). Every record ends with LF.

## Fields used (offsets are 0-based)

| File / copybook | Field | Off | Len | PIC → Java |
|---|---|---|---|---|
| TCATBALF [`CVTRA01Y`](../../app/cpy/CVTRA01Y.cpy) | ACCT-ID / TYPE-CD / CAT-CD | 0/11/13 | 11/2/4 | String |
| | TRAN-CAT-BAL | 17 | 11 | S9(9)V99 → BigDecimal |
| XREFFILE [`CVACT03Y`](../../app/cpy/CVACT03Y.cpy) | CARD-NUM / ACCT-ID (alt key) | 0/25 | 16/11 | String |
| ACCTFILE [`CVACT01Y`](../../app/cpy/CVACT01Y.cpy) | ACCT-ID | 0 | 11 | String (key) |
| | CURR-BAL | 12 | 12 | S9(10)V99 → BigDecimal (written) |
| | CURR-CYC-CREDIT / CYC-DEBIT | 76/88 | 12/12 | S9(10)V99 (set to `00000000000{`) |
| | GROUP-ID | 110 | 10 | String |
| DISCGRP [`CVTRA02Y`](../../app/cpy/CVTRA02Y.cpy) | GROUP+TYPE+CAT key | 0 | 16 | String |
| | DIS-INT-RATE | 16 | 6 | S9(4)V99 → BigDecimal |
| TRANSACT [`CVTRA05Y`](../../app/cpy/CVTRA05Y.cpy) | the full 350-byte record | — | — | built by the Java (see below) |

Zoned codec: the last byte carries the sign (`{`/`A`-`I` positive 0-9, `}`/`J`-`R` negative 0-9). Encoding is
always `{A-I` for ≥0 and `}J-R` for <0, the same as the GnuCOBOL `-fsign=EBCDIC` output. Each field is decoded
from its own slice. All other bytes in the record are copied through unchanged.

## Processing rules (in order)

1. Load XREFFILE into a map `acctId → first card in file order`. Load ACCTFILE (keyed by ACCT-ID, in file order)
   and DISCGRP (keyed by the 16-byte key). A missing or unreadable input file → `ERROR OPENING <file>` (same text as COBOL,
   including `DALY REJECTS FILE` for DISCGRP, R5) → abend.
2. SYSOUT `START OF EXECUTION OF PROGRAM CBACT04C`. Read TCATBALF in file order (it is already in key order). For each record, DISPLAY the 50-byte record.
3. Account break (acct ≠ previous): if not the first account, apply rule 7 to the previous account. Set total=0.
   Look up the account, then the xref. If either is missing, write `ACCOUNT NOT FOUND: <id>`, then
   `ERROR READING ACCOUNT FILE` / `ERROR READING XREF FILE`, then `FILE STATUS IS: NNNN0023`, then abend.
4. Rate lookup with key GROUP-ID+TYPE+CAT. On a miss: `DISCLOSURE GROUP RECORD MISSING`, `TRY WITH DEFAULT GROUP CODE`,
   then retry with `DEFAULT   `. A second miss → `ERROR READING DEFAULT DISCLOSURE GROUP`, `FILE STATUS IS: NNNN0023`, abend.
5. If rate ≠ 0: `monthly = trunc2(bal × rate / 1200)`. Compute it exactly in BigDecimal, then `setScale(2, DOWN)`
   (truncation toward zero), then high-order truncation to 9 integer digits (S9(9)V99). `total += monthly`,
   with the same truncation to S9(9)V99.
6. Write the transaction: `TRAN-ID` = PARM + 6-digit run-wide counter (starts at 000001, +1 per write). Then
   `01`, `0005`, `System` padded to 10, then `Int. for a/c ` + ACCT-ID padded to 100, then the amount (zoned 11),
   then merchant id `000000000`, then 110 spaces (name, city, zip), then the card, then orig TS = proc TS =
   `YYYY-MM-DD-HH.MM.SS.hh0000` from `--now`, then 20 spaces.
7. Account update: `CURR-BAL = (CURR-BAL + total)`, truncated to S9(10)V99 with no size error (R5). Both cycle fields = 0.
   This also happens when total = 0. The record is replaced in place.
8. EOF: **do not update the last account (R1)**. Write ACCTFILE with every record in its original order. SYSOUT
   `END OF EXECUTION OF PROGRAM CBACT04C`, RC 0.
9. Abend: SYSOUT `ABENDING PROGRAM`, exit 16. ACCTFILE is still written with the updates done so far, and
   TRANSACT with the records written so far. This is the harness's view of a partial run and is not compared on error paths.

## Edge cases

| Case | Handling |
|---|---|
| Empty TCATBALF | No transactions. ACCTFILE is unchanged. RC 0. |
| Rate = 0 (e.g. type 03 DEFAULT) | No transaction and no counter increment. The account is still rewritten at the next break. |
| Negative balance or rate | Negative interest, truncated toward zero (R5). |
| Several cards per account | The first xref in file order (R6, not proven by golden). |
| Account in TCATBALF not in ACCTFILE | Abend per rule 3. |
| Last account | Interest is lost, but its transactions are still written (R1). |

## Preserved defects (fix later, deliberately)

- R1: the last account is never rewritten (balance and cycle fields stay stale).
- R2: interest is truncated, not rounded.
- R3: GROUP-ID is blank in the data, so every lookup falls back to DEFAULT. The real lookup still runs first.
- R4: `1400-COMPUTE-FEES` is a no-op.
- R5: the DISCGRP open message says `DALY REJECTS FILE`. Balance overflow is silently truncated.

## Acceptance tests

| AC | Test |
|---|---|
| 1 | `mvn -q verify`: JUnit 5 only. |
| 2, 4 | `GoldenEquivalenceTest#stock`: inputs from `app/data/ASCII`, compare TRANSACT/ACCTFILE/SYSOUT/RC with `legacy/golden/CBACT04C`. |
| 3, 4 | `GoldenEquivalenceTest#afterCbtrn02c`: TCATBALF and ACCTFILE from `legacy/golden/CBTRN02C`, compare with `legacy/golden/CBACT04C-after-CBTRN02C`. |
| 5 | `InterestTest`: a golden case where half-up differs, plus negative truncation toward zero. |
| 6 | `DefectR1Test`: acct `00000000050` output == input, while TRANSACT `2022071800000050` has amount `0000000187G`. |
| 7 | `CharacterizationTest`: DEFAULT fallback + SYSOUT lines. Rate 0 → no transaction but cycle fields zeroed. Counter runs across accounts. Desc and filler are spaces. |
| 8 | `AbendTest`: missing account, missing xref and missing DEFAULT each give RC 16 + `ABENDING PROGRAM`. |
| 9 | `legacy/harness/golden.sh --check` passes, and `git diff --stat legacy/golden legacy/harness .github` is empty. |
