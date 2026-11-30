# CR-1 Intent: INTCALC (`CBACT04C`) to Java 21

## Problem / outcome

**Problem.** Nightly interest calculation runs as COBOL on the mainframe (`app/jcl/INTCALC.jcl` → `CBACT04C`). We are moving batch work off the mainframe, so this job has to run somewhere else.

**Outcome.** A plain Java 21 program in `modernized/cbact04c/` that runs in a container. For the same inputs it produces byte-identical `TRANSACT` (interest transactions) and `ACCTFILE` (updated account master). It keeps every legacy behaviour, including the defects, and characterization tests pin those defects down.

## What the legacy code does today

**Run:** `EXEC PGM=CBACT04C,PARM='2022071800'` (`INTCALC.jcl:22`). The 10-byte PARM-DATE becomes the transaction-ID prefix (`CBACT04C.cbl:176-178`).

### Files

The harness uses canonical text files with one fixed-width record per line and overpunch signs.

| DD | Org / access / open | LRECL | Key | Copybook |
|---|---|---|---|---|
| `TCATBALF` | KSDS, sequential, INPUT | 50 | acct 9(11) + type X(2) + cat 9(4) (cols 1-17) | `CVTRA01Y`: bal S9(9)V99 cols 18-28 |
| `XREFFILE` | KSDS, random, INPUT | 50 | card X(16); **read by AIX** acct 9(11) cols 26-36 | `CVACT03Y` |
| `DISCGRP` | KSDS, random, INPUT | 50 | group X(10) + type X(2) + cat 9(4) | `CVTRA02Y`: rate S9(4)V99 cols 17-22 |
| `ACCTFILE` | KSDS, random, **I-O** (REWRITE) | 300 | acct 9(11) | `CVACT01Y` |
| `TRANSACT` | sequential, OUTPUT | 350 | n/a | `CVTRA05Y` |

Source: `CBACT04C.cbl:28-56, 60-91`. `XREFFIL1` in the JCL is the AIX path. The harness serves it through the alternate key.

### Processing steps

1. Opens all five files. Any status other than `00` abends (`:182-186, 234-323`).
2. Reads `TCATBALF` sequentially in key order (that is, account, type, category) and DISPLAYs each record (`:190-193`).
3. **Account control break.** When the account changes (`:194-206`):
   - every account except the first is written back via `1050-UPDATE-ACCOUNT`;
   - `WS-TOTAL-INT` is reset;
   - the account is read by key (`1100`);
   - the xref is read by acct-id AIX (`1110`), which gives the card number.

   A missing account or xref abends: INVALID KEY displays, then status ≠ `00` → abend (`:372-413`).
4. **Rate lookup** (`1200`, `:415-440`). Reads `DISCGRP` with key (`ACCT-GROUP-ID`, type, cat).
   - Status `23` → DISPLAY `DISCLOSURE GROUP RECORD MISSING` / `TRY WITH DEFAULT GROUP CODE`, then retry with group `DEFAULT` (`1200-A`, `:443-460`).
   - A missing DEFAULT abends.
5. **If rate ≠ 0** (`:214-217`):
   - `WS-MONTHLY-INT = (TRAN-CAT-BAL * DIS-INT-RATE) / 1200`, stored in S9(9)V99 and **truncated, not rounded** (`:464-465`);
   - the amount is added to `WS-TOTAL-INT` (`:467`);
   - a transaction is written (`1300-B`, `:473-516`);
   - `1400-COMPUTE-FEES` runs, which is empty (`:518-519`).
6. **Transaction record** (`:473-500`):
   - `TRAN-ID` = PARM-DATE + 6-digit counter `WS-TRANID-SUFFIX`. The counter runs across the whole run (`:173, 474-480`).
   - type `01`, cat `0005`, source `System`.
   - desc = `Int. for a/c ` + ACCT-ID, space-padded.
   - amount = monthly interest.
   - merchant id 0, merchant name/city/zip blank.
   - card = XREF-CARD-NUM.
   - ORIG-TS and PROC-TS are both set from `FUNCTION CURRENT-DATE` as `YYYY-MM-DD-HH.MM.SS.hh0000` (`:613-626`).
   - The 20-byte FILLER is never initialised, so it holds spaces under the default dialect.
7. **`1050-UPDATE-ACCOUNT`** (`:350-370`):
   - `ACCT-CURR-BAL += WS-TOTAL-INT`;
   - CYC-CREDIT and CYC-DEBIT are set to 0;
   - REWRITE.

   This happens even when the total interest is 0.
8. Closes all files and returns RC 0 (`:224-232`). All abends go through `CEE3ABD` U0999, which the harness maps to exit 16 (`:628-632`).

### Observed behaviour (harness runs, both match golden byte for byte)

| Scenario | TCATBALF in | TRANSACT out | ACCTFILE changed | SYSOUT lines | RC |
|---|---|---|---|---|---|
| `CBACT04C` (stock) | 50 (all `01/0001`, all balances 0) | 50, all amount 0 | 0 of 50 | 152 | 0 |
| `CBACT04C-after-CBTRN02C` | 100 (50 × `01/0001`, 50 × `03/0001`) | 50 (only `01/0001`; DEFAULT `03/0001` has rate 0) | 49 of 50 | 302 | 0 |

- Every lookup falls back to `DEFAULT`, because `ACCT-GROUP-ID` is blank in every account record (`acctdata.txt` cols 102-111).
- For the 50 transactions, I recomputed `bal × 15 / 1200` from the TCATBALF balances:
  - truncation gives **50/50** matches;
  - half-up rounding gives only 22/50.

## Scope

**In**
- Java 21 Maven project `modernized/cbact04c/`, JUnit 5 only.
- Reads and writes the harness's canonical text format (LRECL-fixed lines, LF, overpunch zoned decimals) for the five DDs.
- Same PARM, same abend conditions, same SYSOUT lines.
- An equivalence test against both golden scenarios.
- Characterization tests for the defects listed below.

**Out**
- Fixing any legacy defect, including the last-account write-back.
- Fee logic (`1400`, CR-2).
- CBTRN02C.
- Real VSAM/EBCDIC binary I/O.
- JCL or scheduler changes.
- Container image and deploy plumbing (Deploy stage).

## Acceptance criteria

1. On the stock inputs with PARM `2022071800` and clock `2022-07-18 00:00:00.00`, the Java program's `TRANSACT.txt` and `ACCTFILE.txt` are byte-identical to `legacy/golden/CBACT04C/`.
2. On inputs `ACCTFILE`/`TCATBALF` from `legacy/golden/CBTRN02C/` (others stock), outputs are byte-identical to `legacy/golden/CBACT04C-after-CBTRN02C/`.
3. In both scenarios, SYSOUT is identical to golden `SYSOUT.txt` (152 / 302 lines) and the exit code is 0.
4. Interest is truncated to 2 decimals. A test pins at least one case where rounding would differ.
5. A characterization test pins the last-account defect: in scenario 2, account `00000000050` comes out unchanged (bal `00000019458G`) even though transaction `2022071800000050` charges 18.77 (`0000000187G`).
6. Group fallback works: a missing `(group, type, cat)` key retries `DEFAULT` and prints the two DISPLAY lines. If DEFAULT is also missing, the program aborts with a non-zero exit.
7. A missing account or xref aborts with a non-zero exit, as legacy does.
8. A zero rate means no transaction and no counter increment, but the account is still rewritten with its cycle fields zeroed.
9. Timestamps come from an injectable clock, so runs are reproducible.
10. `mvn -q verify` passes with only JUnit 5 + Surefire. `legacy/golden/` and `legacy/harness/` are untouched.

## Risks and findings

- **D1 (defect, preserve): the last account is never written back.**
  - Cause: the `ELSE PERFORM 1050-UPDATE-ACCOUNT` at `:219-220` is unreachable. EOF is set inside the body, and `PERFORM UNTIL` (`:188`) tests before re-entering.
  - Evidence: golden scenario 2. Account 50 is identical to its input and was not changed by the 18.77 interest. 49 of 50 accounts change.
  - Effect: the transaction is posted but the balance never moves.
- **D2 (preserve): interest is truncated, not rounded.** There is no `ROUNDED` at `:464`. 28 of the 50 scenario-2 amounts would differ under half-up rounding.
- **D3 (latent, preserve): the counter wraps after 999,999 transactions.** `WS-TRANID-SUFFIX` is 9(6) and `ADD` has no SIZE ERROR, so it silently wraps to 000000 and can create duplicate TRAN-IDs. This cannot happen on the sample data.
- **D4 (latent, preserve): overflows truncate silently.** `ACCT-CURR-BAL` S9(10)V99 and `WS-MONTHLY-INT`/`WS-TOTAL-INT` S9(9)V99 lose high-order digits without error. Java must emulate this with modulo truncation rather than raise an error.
- **D5 (data, preserve): the group ID is in the wrong field.** The group code `A000000000` sits in `ACCT-ADDR-ZIP` and `ACCT-GROUP-ID` is blank, so the group-specific rates in `DISCGRP` are never used. SYSOUT prints the MISSING lines for every category record.
- **D6 (preserve): PARM-LENGTH is never checked** (`:476`). A short or absent PARM puts garbage into TRAN-ID.
- **D7: `1400-COMPUTE-FEES` is empty.** No fees are ever charged (CR-2).
- **Risk: the stock scenario proves little.** Every amount is zero and ACCTFILE is unchanged, so scenario 2 is the meaningful test. I'll add synthetic cases for negatives, truncation and multi-account breaks.
- **Risk: the timestamp includes the clock's hundredths.** Java must format `hh0000` from the same frozen clock (`COB_CURRENT_DATE` / `CARDDEMO_CURRENT_DATE` semantics).
- **Risk: two layout details must be reproduced exactly.** The TRAN-DESC tail and the FILLER are spaces, and the overpunch sign of zero is `{`. Both have to be reproduced byte for byte.

## Questions for the approver

1. **Clock source in Java.** Default: read `CARDDEMO_CURRENT_DATE` (16-digit `YYYYMMDDHHMMSSss`) if set, else system UTC time.
2. **Is SYSOUT and exit-code parity in scope?** The CR names only TRANSACT/ACCTFILE. Default: yes, match SYSOUT exactly and exit 16 on abend (like the harness CEE3ABD stub).
3. **File interface.** Default: same canonical text files as the harness, bound by DD name via `DD_<NAME>` env vars or CLI args, so golden files are usable directly.
