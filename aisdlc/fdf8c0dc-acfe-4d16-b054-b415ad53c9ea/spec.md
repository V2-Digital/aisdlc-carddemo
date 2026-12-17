# Spec — CR-1: INTCALC (`CBACT04C`) in Java 21

Run `fdf8c0dc-acfe-4d16-b054-b415ad53c9ea` · Stage: Design · Based on [intent.md](intent.md). Legacy flow, keys
and defects (D1–D9) are recorded there and are not repeated here.

Approver defaults are adopted: SYSOUT and RC parity are in scope (Q1). The file boundary is canonical fixed-width text (Q2).
D1 and D2 are preserved (Q3).

## Interface

`java -jar cbact04c.jar --parm 2022071800 --now 2022071800000000 --dd TCATBALF=<path> --dd XREFFILE=<path>
--dd ACCTFILE=<in>:<out> --dd DISCGRP=<path> --dd TRANSACT=<path>`

- `--parm` is exactly 10 chars, the JCL PARM. `--now` is 16 digits `YYYYMMDDHHMMSSss`, the same form as the
  harness `COB_CURRENT_DATE`. It defaults to the UTC clock.
- DISPLAY lines go to stdout. `CEE3ABD: ABEND U0999` goes to stderr. Exit is 0 or 16.

## Files (canonical text: one record per line, LF, trailing spaces kept)

| DD | Copybook | LRECL | Read as |
|---|---|---|---|
| TCATBALF | `app/cpy/CVTRA01Y.cpy` | 50 | sorted by key 0–16 (KSDS order). CR/LF are stripped. |
| XREFFILE | `app/cpy/CVACT03Y.cpy` | 50 | lines are right-padded with spaces to 50 (stock lines are 36). The map is acct→card, **first in card-num order** (D9). |
| ACCTFILE | `app/cpy/CVACT01Y.cpy` | 300 | map by acct-id. Output is **all** records in key order: rewritten ones replaced, the rest byte-for-byte. |
| DISCGRP | `app/cpy/CVTRA02Y.cpy` | 50 | map by key 0–15 |
| TRANSACT | `app/cpy/CVTRA05Y.cpy` | 350 | written in processing order |

Fields this program touches (0-based offset, length):

| Field | Off | Len | PIC | Java |
|---|---|---|---|---|
| TRANCAT-ACCT-ID / TYPE-CD / CD | 0 / 11 / 13 | 11 / 2 / 4 | 9(11) X(2) 9(4) | String |
| TRAN-CAT-BAL | 17 | 11 | S9(9)V99 | BigDecimal, scale 2 |
| XREF-CARD-NUM / XREF-ACCT-ID | 0 / 25 | 16 / 11 | X(16) 9(11) | String |
| ACCT-ID | 0 | 11 | 9(11) | String |
| ACCT-CURR-BAL | 12 | 12 | S9(10)V99 | BigDecimal |
| ACCT-CURR-CYC-CREDIT / DEBIT | 76 / 88 | 12 / 12 | S9(10)V99 | set to `00000000000{` |
| ACCT-GROUP-ID | 110 | 10 | X(10) | String (blank in data, D3) |
| DIS-GROUP-KEY / DIS-INT-RATE | 0 / 16 | 16 / 6 | X(16) S9(4)V99 | String / BigDecimal |
| TRAN-RECORD (all fields) | see copybook | 350 | — | built as in rule 5 |

**Zoned sign codec.** The last byte carries the sign and the final digit: `{`/`A`–`I` mean +0..9, `}`/`J`–`R` mean −0..9.
A plain digit is read as positive. Writing uses `{A-I}` for values ≥ 0, including zero (never `}`), and `}J-R` for
negatives. When writing, the value is reduced modulo 10^n integer digits: high-order truncation, no error (D7).

## Processing rules (in order)

1. Print `START OF EXECUTION OF PROGRAM CBACT04C`. Load all files. A missing or unreadable file causes an abend
   (rule 8) with the COBOL open message for that DD. The DISCGRP message stays `ERROR OPENING DALY REJECTS FILE` (D5).
2. For each TCATBAL record, print the 50-byte record verbatim.
3. If the acct-id differs from the previous one:
   a. If this is not the first record, update the previous account (rule 6).
   b. Set total = 0.
   c. Look up the account. On a miss, print `ACCOUNT NOT FOUND: <id>`, `ERROR READING ACCOUNT FILE` and
      `FILE STATUS IS: NNNN0023`, then abend.
   d. Look up the xref. On a miss, print the same lines with `ERROR READING XREF FILE`, then abend.
4. Look up the rate with key = ACCT-GROUP-ID(10) + TYPE-CD(2) + CAT-CD(4).
   - On a miss, print `DISCLOSURE GROUP RECORD MISSING` and `TRY WITH DEFAULT GROUP CODE`, then retry with group
     `DEFAULT   `.
   - On a default miss, print `ERROR READING DEFAULT DISCLOSURE GROUP` and `FILE STATUS IS: NNNN0023`, then abend.
5. If rate ≠ 0:
   - monthly = `bal × rate / 1200`. Use an exact product, then divide to scale 2 with `RoundingMode.DOWN`
     (truncate toward zero, D2). Then reduce to 9 integer digits.
   - total += monthly, reduced to S9(9)V99.
   - suffix += 1, mod 10^6 (D7).
   - Write one TRANSACT record:
     - id = parm + suffix zero-padded to 6; type `01`; cat `0005`; source `System` padded to 10
     - desc = `Int. for a/c ` + ACCT-ID, space-padded to 100 (D8)
     - amt = monthly; merchant-id `000000000`; name/city/zip spaces; card = xref card
     - orig-ts = proc-ts = `YYYY-MM-DD-HH.MM.SS.hh0000` from `--now`; filler is 20 spaces
6. Update account: CURR-BAL += total (reduced to S9(10)V99), cycle credit = cycle debit = 0, and every other byte
   unchanged. The record replaces the account in the output map.
7. At EOF, do **not** update the last account (D1). Print `END OF EXECUTION OF PROGRAM CBACT04C`. Write
   TRANSACT and ACCTFILE. Exit 0.
8. Abend: print `ABENDING PROGRAM` to stdout and `CEE3ABD: ABEND U0999` to stderr, then exit 16. No output files
   are written or replaced. This differs from VSAM, where earlier REWRITEs persist; it is acceptable under Q2
   and flagged below.

## Edge cases

| Case | Handling |
|---|---|
| Empty TCATBALF | No transactions. ACCTFILE is copied unchanged. RC 0. SYSOUT has 2 lines. |
| Negative balance | Truncate toward zero (−4.789 → −4.78). Write with a `J`–`R`/`}` sign. A zero result prints as `{`. |
| Rate = 0 | No transaction and no suffix increment. The account is still updated (cycle fields zeroed). |
| Non-DEFAULT group hit | Use that rate. No MISSING lines. |
| Several categories per account | One transaction per non-zero-rate category. The total is the sum of truncated amounts. |
| Account in ACCTFILE but not TCATBAL | Output byte-identical to input. |
| Duplicate xref acct-id | Use the first card in card-number order (D9, unverified against BDB). |
| Overflow of amount, balance or suffix | Silent high-order truncation (D7). Not reachable on golden data. |

## Preserved defects (fix later, deliberately)

- **D1:** The last account in TCATBALF is never rewritten.
- **D2:** Interest is truncated, not rounded.
- **D3:** The lookup uses blank `ACCT-GROUP-ID`, so it always falls back to DEFAULT on current data.
- **D4:** The fees step is a no-op (CR-2).
- **D5:** The DISCGRP open-error text says "DALY REJECTS".
- **D6:** The TRAN-ID date (`--parm`) and the timestamps (`--now`) are independent.
- **D7:** No size-error checks; values wrap or truncate silently.
- **D8:** The desc tail and filler are spaces.
- **D9:** A non-unique AIX takes the first card.

## Acceptance tests → intent criteria

| Test | AC |
|---|---|
| `mvn -q verify`, Java 21, deps = JUnit 5 + Surefire only | 1 |
| `GoldenTest.stock`: TRANSACT, ACCTFILE, SYSOUT and RC equal `legacy/golden/CBACT04C/` | 2 |
| `GoldenTest.afterCbtrn02c`: inputs from `legacy/golden/CBTRN02C/`, output equals `golden/CBACT04C-after-CBTRN02C/` | 3 |
| `CharacterizationTest.truncatesNotRounds`: a golden amount where `bal×15/1200` has 3rd decimal ≥ 5 | 4 |
| `CharacterizationTest.lastAccountNotRewritten`: acct `00000000050` is unchanged and its tran `2022071800000050` is 18.77 | 5 |
| `CharacterizationTest.defaultFallback` / `zeroRateNoTran` / `groupHit` | 6 |
| `AbendTest`: missing account / xref / DEFAULT rate → exit 16, SYSOUT tail as rule 3/4, no outputs | 7 |
| `ZonedTest` round-trips all 20 sign chars, and `RecordIoTest` checks LF, trailing spaces and LRECL | 8 |
| `SyntheticCobolTest`: Java equals COBOL on the synthetic cases (negative balance, group hit, multi-category, abends) | R1 |
