# CR-1 Intent: INTCALC (`CBACT04C`) to Java 21

## Problem / outcome

**Problem.** Interest on card accounts is calculated every night by a mainframe COBOL batch job (`INTCALC`, program `CBACT04C`). We are taking batch work off the mainframe, so this job has to run somewhere else.

**Outcome.** A plain Java 21 program in `modernized/cbact04c/` that runs in a container. For the same inputs it produces byte-identical outputs to the COBOL: the interest transactions (`TRANSACT`) and the updated account master (`ACCTFILE`). Both golden scenarios prove this. Business behaviour does not change, including the known defects. Those are pinned by tests and listed below for a separate decision.

## What the legacy code does today

**Job.** `app/jcl/INTCALC.jcl:22` runs `EXEC PGM=CBACT04C,PARM='2022071800'`. The PARM is the run date. It becomes the prefix of every new transaction ID.

**Files** (paths are `app/cbl/CBACT04C.cbl`):

| DD | Use | Org / access | LRECL | Key | Layout |
|---|---|---|---|---|---|
| `TCATBALF` | input, driver | KSDS, sequential (`:28-32`) | 50 | acct(11)+type(2)+cat(4), pos 1-17 | `CVTRA01Y`: balance `S9(9)V99` at 18-28 |
| `XREFFILE` | input | KSDS, random by **alt key** acct id (`:34-39`) | 50 | card(16) primary; acct(11) at 26-36 alt | `CVACT03Y` |
| `XREFFIL1` | AIX path | not needed in harness | n/a | n/a | n/a |
| `DISCGRP` | input | KSDS, random (`:47-51`) | 50 | group(10)+type(2)+cat(4) | `CVTRA02Y`: rate `S9(4)V99` at 17-22 |
| `ACCTFILE` | **I-O**, rewrite (`:41-45`, `:291`) | KSDS, random | 300 | acct(11) | `CVACT01Y`: bal 13-24, cyc credit 71-82, cyc debit 83-94, group id 105-114 |
| `TRANSACT` | **output**, new (`:53-56`, `:309`) | sequential, RECFM=F | 350 | n/a | `CVTRA05Y` |

**Processing steps**

1. Open all files. Any open status other than `00` abends (`:234-323`).
2. Read `TCATBALF` sequentially. Each record is DISPLAYed to SYSOUT (`:190-193`).
3. **Control break on account id** (`:194-205`). When the account changes and this is not the first record, rewrite the previous account (`1050`). Then reset the accumulated interest, read the account by key (`1100`, `:372`), and read the xref by account id via the alternate key (`1110`, `:393`).
4. **Rate lookup** (`1200`, `:415-440`). Key = `ACCT-GROUP-ID` + type + cat. On status `23` (not found), print `DISCLOSURE GROUP RECORD MISSING` / `TRY WITH DEFAULT GROUP CODE` and retry with group `DEFAULT` (`1200-A`, `:443`). A second miss abends.
5. If the rate is not 0 (`:214`):
   - Monthly interest = `bal × rate / 1200` (`1300`, `:464-465`). There is no `ROUNDED`, so the result is **truncated** to 2 dp. It is added to the account total (`:467`).
   - Write one transaction (`1300-B`, `:473-515`):
     - ID = PARM date + 6-digit running suffix (`:474-480`).
     - Type `01`, cat `0005`, source `System`.
     - Description `Int. for a/c ` + acct id.
     - Amount = monthly interest. Merchant id 0, merchant name/city/zip spaces.
     - Card = xref card number.
     - Orig and proc timestamps = current date in `YYYY-MM-DD-HH.MM.SS.hh0000` form (`:613-626`).
6. `1400-COMPUTE-FEES` is performed and is empty (`:518-520`).
7. **Account update** (`1050`, `:350-370`): balance += total interest. Cycle credit and cycle debit are set to 0. REWRITE.
8. At EOF, close all files and GOBACK with RC 0 (`:224-232`).

**Errors.** Any unexpected file status prints a message and `FILE STATUS IS: NNNN<status>` (`9910`, `:635-648`). It then calls `CEE3ABD` with abend 999 (`:628-632`). The harness exits with 16.

**Observed run** (`legacy/harness/run.sh CBACT04C`): RC 0. TRANSACT 50, ACCTFILE 50, SYSOUT 152 lines, all identical to `legacy/golden/CBACT04C`.
- Stock data: all 50 TCATBAL balances are 0, so all 50 transactions have amount `0000000000{`.
- In the after-CBTRN02C scenario, TCATBAL has 100 records: type `01` and `03` for each of the 50 accounts. DEFAULT type `03` has rate 0, so only the 50 type-`01` rows produce transactions.
- Example: account 1 balance 1164.87 at 15.00% gives 14.560875, which is written as **14.56** (`0000000145F`). This confirms truncation.

## Scope

**In**
- A Java 21 / Maven / JUnit 5 rewrite of CBACT04C in `modernized/cbact04c/`. It reads and writes the harness's canonical text format: one fixed-width record per line, LF line endings, zoned overpunch signs.
- The same inputs, PARM date, injectable clock, outputs, SYSOUT text and return code as COBOL.
- An equivalence test against both golden scenarios.
- Characterization tests for each quirk listed under Risks.

**Out**
- Fixing any legacy defect.
- Implementing fees (`1400`, CR-2).
- CBTRN02C, or other jobs and the scheduler.
- Container image and deploy plumbing (Deploy stage).
- EBCDIC/VSAM binary I/O.
- Changes to the legacy code, golden files or harness.

## Acceptance criteria

1. `mvn -q verify` in `modernized/cbact04c/` passes on Java 21 with only JUnit 5 + Surefire.
2. Scenario `CBACT04C`: stock inputs from `app/data/ASCII`, PARM `2022071800`, clock `2022-07-18 00:00:00.00`. `TRANSACT.txt` (50 records) and `ACCTFILE.txt` (50 records) are byte-identical to `legacy/golden/CBACT04C/`.
3. Scenario `CBACT04C-after-CBTRN02C`: `ACCTFILE`/`TCATBALF` come from `legacy/golden/CBTRN02C/`, everything else as in criterion 2. Both outputs are byte-identical to `legacy/golden/CBACT04C-after-CBTRN02C/`.
4. SYSOUT is byte-identical to golden `SYSOUT.txt` (152 / 302 lines), and the exit code equals `RC.txt` (0). *(Default: included. See Q1.)*
5. Interest is truncated, not rounded. Pinned by a test: 1164.87 × 15.00 / 1200 → 14.56.
6. A missing group-specific rate falls back to `DEFAULT` and prints the two SYSOUT lines. A missing `DEFAULT` rate abends with RC 16.
7. A zero rate writes no transaction and still takes part in the account update.
8. The last-account defect is preserved and pinned by a test: the final account in TCATBAL is not rewritten.
9. Transaction IDs are PARM date + a 6-digit sequence across the whole run. Timestamps come from the injected clock in `YYYY-MM-DD-HH.MM.SS.hh0000` form. Unset bytes are spaces (TRAN-DESC tail, FILLER 331-350).
10. If an account or xref is not found, or any other I/O error occurs: print the same message and `FILE STATUS IS: NNNN…` line, then exit with 16.

## Risks and findings

- **D1: the last account is never updated (defect, preserve).** `CBACT04C.cbl:188-221` tests the `PERFORM UNTIL END-OF-FILE = 'Y'` condition before the body. After EOF is set at `:340`, the `ELSE PERFORM 1050-UPDATE-ACCOUNT` at `:219-220` is never reached. Evidence from `golden/CBACT04C-after-CBTRN02C`:
  - Account `00000000050` is charged 18.77 (`0000000187G`) in TRANSACT.
  - That account's ACCTFILE record is byte-identical to `golden/CBTRN02C/ACCTFILE.txt`.
  - Only 49 of 50 account records change.
  - Business impact: one account per run gets an interest transaction but no balance update, and its cycle totals are not reset.
- **D2: interest truncates instead of rounding** (`:464`, no `ROUNDED`). The customer is under-charged by up to 0.01 per category per month. Negative balances truncate toward zero. Preserve.
- **D3: fees are not implemented.** `1400-COMPUTE-FEES` is empty (`:518-520`). Tracked as CR-2.
- **F1: the disclosure group never matches on sample data.** `ACCT-GROUP-ID` is blank and `A000000000` sits in `ACCT-ADDR-ZIP`. Every lookup falls back to `DEFAULT` (100 `MISSING` lines in the after-scenario SYSOUT). Group-specific rates (`A000000000`, `ZEROAPR`) are never exercised by golden, so unit tests must cover them.
- **F2: silent overflow and truncation.** `WS-TRANID-SUFFIX 9(6)` wraps after 999,999 transactions, giving duplicate IDs. `WS-MONTHLY-INT S9(9)V99` and the `ACCT-CURR-BAL` add have no `ON SIZE ERROR`, so high-order digits are lost. Java must reproduce modulo-10ⁿ truncation, not throw or widen.
- **F3: there is no timestamp per run.** `CURRENT-DATE` is read per transaction (`:614`). Java needs an injectable clock, otherwise timestamps will drift between records.
- **F4: misleading messages.** The DISCGRP open error says `ERROR OPENING DALY REJECTS FILE` (`:281`). The xref miss message says `ACCOUNT NOT FOUND` (`:397`). Preserve the text.
- **F5: PARM handling.** PARM is used as exactly 10 bytes. `PARM-LENGTH` is ignored (`:176-178`). A short or absent PARM gives undefined bytes in COBOL. Proposed Java behaviour: pad with spaces or truncate to 10.
- **Risk: number encoding.** Overpunch sign handling (`{`/`}`, `A-I`, `J-R`) must match `-fsign=EBCDIC`, including writing `{` for +0. This needs focused unit tests.

## Questions for the approver

1. **Should SYSOUT and RC be in the equivalence contract, or only TRANSACT/ACCTFILE?** *Default: include them.* They are deterministic, the golden files exist, and ops runbooks may rely on the messages.
2. **Who decides on D1 (last-account update) and D2 (truncation)?** They are financially material. *Default: preserve them in CR-1 as the CR requires, and raise them as separate CRs for the business owner.*
3. **What file format should Java use?** *Default: the canonical text format* (the same format as `golden/`), with files passed by DD-named paths or environment variables. Real VSAM/EBCDIC conversion would stay at the platform boundary, out of scope.
