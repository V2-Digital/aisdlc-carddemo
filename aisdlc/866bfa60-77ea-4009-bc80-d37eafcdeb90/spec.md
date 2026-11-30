# CR-1 Spec: `CBACT04C` in Java 21 (behaviour-preserving)

The legacy behaviour, with file:line refs, is in [intent.md](intent.md). This spec pins the details the Java code must reproduce **exactly**. Q1-Q3 take the defaults in the intent: SYSOUT and RC must match, the clock comes from `CARDDEMO_CURRENT_DATE`, and nothing is written on abend.

## Invocation

`java -jar cbact04c.jar <PARM-DATE> <IN_DIR> <OUT_DIR>`

- **`PARM-DATE`:** taken as-is. Padded with spaces or cut to 10 characters, never validated.
- **`IN_DIR`:** holds the input files `TCATBALF.txt`, `XREFFILE.txt`, `ACCTFILE.txt` and `DISCGRP.txt`.
- **`OUT_DIR`:** receives `TRANSACT.txt`, `ACCTFILE.txt`, `SYSOUT.txt` and `RC.txt`. These names match the harness's output layout.
- **Clock:** an injectable `java.time.Clock`. The CLI reads `CARDDEMO_CURRENT_DATE` (`YYYYMMDDHHMMSSss`, UTC) when it is set, and the system UTC clock otherwise.

## Files

Text format: one record per line, LF endings. On read:

- a trailing `\r` is stripped (`tcatbal.txt` is a mix of CRLF and LF);
- short lines are padded with spaces to the LRECL (`cardxref.txt` lines are 36 bytes, LRECL 50).

All files are written with LF endings and a final LF.

| DD | Copybook | Fields read / written (offset, len, PIC → Java) |
|---|---|---|
| `TCATBALF` in | `app/cpy/CVTRA01Y.cpy` | key 0/17 `X` → String (acct 0/11, type 11/2, cat 13/4); bal 17/11 `S9(9)V99` → BigDecimal |
| `XREFFILE` in | `app/cpy/CVACT03Y.cpy` | card 0/16 `X`; acct-id 25/11 `9(11)`, the alternate key |
| `DISCGRP` in | `app/cpy/CVTRA02Y.cpy` | key 0/16 (group 10 + type 2 + cat 4); rate 16/6 `S9(4)V99` → BigDecimal |
| `ACCTFILE` in/out | `app/cpy/CVACT01Y.cpy` | id 0/11; curr-bal 12/12 `S9(10)V99`; cyc-credit 78/12 and cyc-debit 90/12 `S9(10)V99`; group-id 112/10 `X`. The other bytes are copied through unchanged. |
| `TRANSACT` out | `app/cpy/CVTRA05Y.cpy` | the full 350-byte record (see rule 5) |

- KSDS inputs are processed **in primary-key order**. TCATBAL is sorted by its 17-byte key before the run.
- `ACCTFILE.txt` is written as every input record in acct-id order, with rewritten records replaced.
- XREF by acct-id returns the **first match in file order** (R7).

## Zoned decimal (overpunch)

- **Decode:** the last byte is `{`/`A`-`I` for +0..9, or `}`/`J`-`R` for −0..9. A plain digit counts as positive.
- **Encode:** works on the absolute value, truncated to the field's digits (modulo 10^n). Sign: `}`/`J`-`R` only when the value is < 0. A zero is always written as `{`.

## Processing rules (in order)

1. **Open.** If an input file is missing or unreadable: print `ERROR OPENING …` (the intent's per-DD text, including R5 `DALY REJECTS`), then the abend sequence.
2. **Start.** SYSOUT gets `START OF EXECUTION OF PROGRAM CBACT04C`. The transaction counter is set to 0, the first-time flag is on, and `lastAcct` is set to spaces.
3. **Each TCATBAL record, in key order:**
   1. Print the raw 50-byte record to SYSOUT.
   2. If acct ≠ `lastAcct`:
      - If this is not the first record, **rewrite** the held account (rule 6).
      - Set total = 0. Set `lastAcct` = acct.
      - Read ACCOUNT. If it is not found, print `ACCOUNT NOT FOUND: <acct>`, `ERROR READING ACCOUNT FILE` and `FILE STATUS IS: NNNN0023`, then abend.
      - Read XREF the same way. The second message line is `ERROR READING XREF FILE`.
   3. **Rate.** The key is `ACCT-GROUP-ID` + type + cat. If it is missing, print `DISCLOSURE GROUP RECORD MISSING` and `TRY WITH DEFAULT GROUP CODE`, then retry with `DEFAULT` padded with spaces to 10 bytes. If that is also missing, print `ERROR READING DEFAULT DISCLOSURE GROUP` and `FILE STATUS IS: NNNN0023`, then abend.
   4. If rate ≠ 0:
      - `monthly = trunc2(bal × rate / 1200)`, truncated toward zero to 2 decimals and then to 9 integer digits (mod 10^9, sign kept).
      - `total = (total + monthly)`, also mod 10^9.
      - Write the transaction (rule 5).
4. **End of file.** The held last account is **not** rewritten (R1).
5. **Transaction record**, 350 bytes:
   - `counter += 1` (as `9(6)`, mod 10^6)
   - `TRAN-ID` = PARM(10) + counter as 6 digits
   - type `01`, cat `0005`, source `System` padded to 10 bytes
   - desc `Int. for a/c ` + acct, padded to 100 bytes
   - amount `S9(9)V99` = monthly
   - merchant id `000000000`
   - name, city and zip as spaces (50 + 50 + 10)
   - card from XREF
   - orig-ts = proc-ts = `yyyy-MM-dd-HH.mm.ss.hh0000` from the clock, read once per transaction
   - FILLER: 20 spaces
6. **Account rewrite:**
   - `curr-bal = (curr-bal + total)`, mod 10^10, sign kept
   - cyc-credit = cyc-debit = 0, written as `00000000000{`
7. **Normal end.** SYSOUT gets `END OF EXECUTION OF PROGRAM CBACT04C`. The program writes all four outputs and `RC.txt` = `0`, then exits 0.
8. **Abend.** SYSOUT gets `ABENDING PROGRAM`. Stderr gets `CEE3ABD: ABEND U0999`. Only `SYSOUT.txt` and `RC.txt` = `16` are written: no `TRANSACT`, no `ACCTFILE` (Q3). The program exits 16.

## Edge cases

| Case | Handling |
|---|---|
| Negative balance, e.g. `00000007630}` | Interest is negative, truncated toward zero (−0.005 → 0, written `{`) |
| Balance 0, rate ≠ 0 | A zero-amount transaction is still written (R3) |
| Rate 0 (types 02/03 in DEFAULT) | No transaction, no counter increment. The account still counts for the break. |
| Account with no TCATBAL rows | Copied through unchanged |
| Overflow of monthly, total or balance | High-order digits are dropped silently, with no error (R4) |
| Group id blank | Falls back to DEFAULT and prints 2 lines per record (R2) |
| Empty TCATBAL | START and END lines only, 0 transactions, ACCTFILE unchanged |

## Preserved defects (fix later, deliberately)

- **R1:** the last account processed is never rewritten.
- **R2:** blank `ACCT-GROUP-ID`, so every lookup uses DEFAULT and logs noise.
- **R3:** zero-amount interest transactions are written.
- **R4:** interest is truncated, not rounded. The truncated monthly amounts are accumulated, and overflow is silent.
- **R5:** the DISCGRP open error says `DALY REJECTS FILE`.
- **R6:** interest is posted as type 01 / cat 0005, and an empty fee step runs (no Java equivalent is needed).

## Acceptance tests → intent AC

| Test | AC |
|---|---|
| `mvn -f modernized/cbact04c test` green; pom has JUnit 5 and Surefire only | 1 |
| `GoldenEquivalenceTest.stock`: TRANSACT and ACCTFILE byte-equal to `legacy/golden/CBACT04C/` | 2 |
| `GoldenEquivalenceTest.afterPosting`: inputs from `golden/CBTRN02C`; byte-equal; acct `00000000050` unchanged | 3, 8 (R1) |
| The same two tests also compare SYSOUT (152 / 302 lines) and RC `0` | 4 |
| `InterestTest`: acct 2 (2339.97 × 15 → 29.24), negatives, −0 → `{`, overflow mod 10^9 / 10^10 | 5, 8 (R4) |
| `ZonedTest`: round-trip of all 20 sign characters; zero encodes as `{` | 6 |
| `AbendTest`: missing group → DEFAULT; missing DEFAULT, account or xref → messages, RC 16, no TRANSACT or ACCTFILE | 7 |
| `DefectTest`: R1 last account, R2 fallback lines, R3 zero-amount transaction, R5 message text | 8 |
