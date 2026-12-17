# Intent — CR-1: Modernise INTCALC (`CBACT04C`) to Java 21

Run `fdf8c0dc-acfe-4d16-b054-b415ad53c9ea` · Stage: Plan

## Problem / outcome

**Problem.** The nightly interest calculation runs only as COBOL on the mainframe (`app/jcl/INTCALC.jcl` →
`app/cbl/CBACT04C.cbl`). That keeps a core cards batch tied to the mainframe we are leaving.

**Outcome.** A plain Java 21 program in `modernized/cbact04c/` can run in a container. For the same inputs it
produces byte-identical interest transactions (`TRANSACT`) and an updated account master (`ACCTFILE`), proven on
golden scenarios `CBACT04C` and `CBACT04C-after-CBTRN02C`. It reproduces legacy behaviour exactly, defects
included. The defects are listed below for a separate decision.

## What the legacy code does today

Evidence: I ran `legacy/harness/run.sh CBACT04C` on stock data and with `INPUT_DIR=legacy/golden/CBTRN02C`.
Both runs match their golden directories byte for byte (TRANSACT, ACCTFILE, SYSOUT, RC).

### Files (JCL `INTCALC.jcl` STEP15, `PARM='2022071800'`)

| DD | Org / access | LRECL | Key | Use | Copybook |
|---|---|---|---|---|---|
| `TCATBALF` | KSDS, sequential | 50 | acct(11)+type(2)+cat(4), offset 0 | input, driver | `CVTRA01Y` |
| `XREFFILE` | KSDS, random, **via AIX** | 50 | card(16); AIX acct-id(11) @25, non-unique | input | `CVACT03Y` |
| `ACCTFILE` | KSDS, random, **I-O** | 300 | acct-id(11) @0 | read + REWRITE | `CVACT01Y` |
| `DISCGRP` | KSDS, random | 50 | group(10)+type(2)+cat(4) @0 | input (rates) | `CVTRA02Y` |
| `TRANSACT` | sequential, OUTPUT | 350 | — | new interest trans | `CVTRA05Y` |

Keys are from the IDCAMS jobs `TCATBALF.jcl:40`, `XREFFILE.jcl:43,74`, `ACCTFILE.jcl:40` and `DISCGRP.jcl:40`. The
JCL's `XREFFIL1` AIX path is the alternate-key read. In the harness, the files are the fixed-width text format of
`app/data/ASCII` with overpunch signs.

### Processing steps (`CBACT04C.cbl`)

1. Open all five files. Any status other than `00` → DISPLAY, then abend U999 (`:234-323`, `:628-632`).
2. Read `TCATBALF` sequentially in key order. Each record adds 1 to the count and DISPLAYs the 50-byte record
   (`:188-193`, `:325-348`).
3. **Account break** (`:194-206`). When the account id changes, and it is not the first record:
   - Rewrite the previous account (step 6).
   - Reset the total interest to 0.
   - Random-read `ACCTFILE` by account id (`:372-391`).
   - Read `XREFFILE` by the alternate key acct-id to get the card number (`:393-413`).
   - A missing account or xref → `ACCOUNT NOT FOUND`, then abend.
4. **Rate lookup** (`:210-213`, `:415-460`). The DISCGRP key is `ACCT-GROUP-ID` + `TRANCAT-TYPE-CD` +
   `TRANCAT-CD`.
   - Status `23` → DISPLAY `DISCLOSURE GROUP RECORD MISSING` / `TRY WITH DEFAULT GROUP CODE`, then retry with
     group `DEFAULT`.
   - A miss on the default → abend.
5. **Interest** runs only if `DIS-INT-RATE ≠ 0` (`:214-217`).
   - `WS-MONTHLY-INT = (TRAN-CAT-BAL × DIS-INT-RATE) / 1200`, **truncated** (no `ROUNDED`) to `S9(9)V99`
     (`:464-465`).
   - The amount is added to `WS-TOTAL-INT` (`:467`), and one transaction is written (`:473-515`):
     - `TRAN-ID` = PARM date (10) + 6-digit running suffix (`:474-480`)
     - type `01`, cat `0005`, source `System` (`:482-484`)
     - desc `Int. for a/c ` + `ACCT-ID` (`:485-489`)
     - amount = monthly interest; merchant id 0; merchant name/city/zip spaces (`:490-494`)
     - card = xref card (`:495`)
     - orig-ts = proc-ts = `CURRENT-DATE` as `YYYY-MM-DD-HH.MM.SS.hh0000` (`:496-498`, `:613-626`)
   - Then `1400-COMPUTE-FEES` runs, which is empty (`:518-520`).
6. **Account update** (`:350-370`): `ACCT-CURR-BAL += WS-TOTAL-INT`, cycle credit and cycle debit set to 0, then
   REWRITE.
7. At EOF, close the files and DISPLAY the end message. RC 0 (`:224-232`).

### Business rules observed in data

- Stock `discgrp.txt` `DEFAULT` rates: type 01 cat 0001 = **1.50%**. Type 02/03/07 = 0. Types 04/05/06 = 1.50.
- Every lookup falls back to `DEFAULT`, because `ACCT-GROUP-ID` is blank. The value `A000000000` sits in
  `ACCT-ADDR-ZIP`.
- Stock run: 50 TCATBAL records, all type/cat `01/0001` and balance 0. Output is 50 zero-amount transactions;
  ACCTFILE equals `acctdata.txt`; SYSOUT has 152 lines.
- After-CBTRN02C run: 100 TCATBAL records (50 × `01/0001`, 50 × `03/0001` at rate 0). Output is 50
  non-zero transactions; SYSOUT has 302 lines.
- I checked the 50 transaction amounts against `bal×15/1200`. Truncation matches all 50; rounding would match
  only 22.

## Scope

**In:**
- Java 21 Maven project `modernized/cbact04c/` (JUnit 5 only).
- It reads TCATBALF, XREFFILE, ACCTFILE and DISCGRP and writes TRANSACT and the updated ACCTFILE, in the
  harness's canonical fixed-width text format.
- PARM date and the processing timestamp are inputs, so runs are deterministic.
- Equivalence tests against both golden scenarios.
- Characterization tests that pin each defect below.

**Out:**
- Fixing any legacy defect.
- CR-2 (fees, `1400-COMPUTE-FEES`).
- CBTRN02C.
- Real VSAM/EBCDIC binary I/O.
- Scheduler/JCL changes, container image and deployment wiring (the Deploy stage owns these).
- Changes to `legacy/` or `.github/`.

## Acceptance criteria

1. `mvn -q verify` in `modernized/cbact04c/` passes on Java 21, with only JUnit 5 and Surefire as
   dependencies.
2. On stock inputs with PARM `2022071800` and timestamp `2022-07-18 00:00:00.00`:
   - `TRANSACT` is byte-identical to `legacy/golden/CBACT04C/TRANSACT.txt` (50 records).
   - `ACCTFILE` is byte-identical to `legacy/golden/CBACT04C/ACCTFILE.txt` (50 records).
3. Same check with ACCTFILE and TCATBALF from `legacy/golden/CBTRN02C/`: output is byte-identical to
   `legacy/golden/CBACT04C-after-CBTRN02C/{TRANSACT,ACCTFILE}.txt`.
4. Interest is truncated toward zero, not rounded. A test pins at least one golden amount where the two differ.
5. A test pins the last-account defect: the last account's record is unchanged, although its interest
   transaction is written (account `00000000050`, 18.77).
6. Fallback to the `DEFAULT` disclosure group is applied when the account's group key is missing. A rate of 0
   produces no transaction.
7. Fatal conditions end with a non-zero exit and no partial "success": a missing account, a missing xref, or a
   missing DEFAULT rate.
8. Fixed-width output uses LF endings, keeps trailing spaces, and writes overpunch signs (`{ A-I } J-R`).

## Risks and findings

| # | Finding | Evidence | Treatment |
|---|---|---|---|
| D1 | **Last account never rewritten.** The `ELSE PERFORM 1050-UPDATE-ACCOUNT` at EOF is unreachable, because `PERFORM UNTIL` tests before the body (`:188-221`). | Golden after-run: account 50 is charged 18.77 (`0000000187G`, tran `2022071800000050`), but its ACCTFILE record is identical to the CBTRN02C input (bal `00000019458G`, cycle fields not zeroed). 49 of 50 records change. | Preserve and pin. Flag for decision. |
| D2 | **Interest is truncated, not rounded** (`:464`, no `ROUNDED`). | Truncation matches 50/50 amounts; rounding matches 22/50. | Preserve. The business should confirm the policy. |
| D3 | **Wrong group field.** The group code is in `ACCT-ADDR-ZIP`; `ACCT-GROUP-ID` is blank. Every lookup misses and uses DEFAULT. | SYSOUT prints `DISCLOSURE GROUP RECORD MISSING` for every TCATBAL record. | Data issue. Preserve the lookup logic. |
| D4 | `1400-COMPUTE-FEES` is empty (`:518-520`). | Source. | Out of scope (CR-2). |
| D5 | **Wrong error text on DISCGRP open failure:** `ERROR OPENING DALY REJECTS FILE` (`:281`). | Source. | Preserve the text if SYSOUT is in scope. |
| D6 | **Two date sources.** `TRAN-ID` uses the PARM date; the timestamps use the wall clock. A rerun on another day gives the same IDs with different timestamps. | `:476`, `:614`. | Java takes both as inputs. |
| D7 | **Silent overflow.** There is no `ON SIZE ERROR`. The 6-digit TRAN-ID suffix wraps after 999,999 transactions. Interest and balance overflow truncate high-order digits. | `:173`, `:464`, `:352`. | Preserve COBOL truncation semantics. Not reachable on golden data. |
| D8 | **Uninitialised fields.** The `TRAN-RECORD` desc tail and FILLER are never initialised; they are spaces in the default dialect (x'00' under `-std=ibm`). | `legacy/README.md` quirks. | Emit spaces, as the golden output does. |
| D9 | **Non-unique AIX.** The xref read takes the *first* card for the account. | `XREFFILE.jcl:75` `NONUNIQUEKEY`. | Golden data has 1 card per account (0 duplicate acct ids). Java takes the first in base-key order. Note it as a risk. |
| R1 | **Zero coverage of some paths.** Golden data never has a negative balance, a non-DEFAULT group hit, or multiple non-zero categories per account. | Data analysis above. | Add synthetic characterization tests. Signs follow COBOL truncation toward zero. |

## Questions for the approver

1. **Is SYSOUT/RC parity required, or only TRANSACT and ACCTFILE?** *Default:* also reproduce SYSOUT
   line for line (to stdout) and RC 0. This is cheap and strengthens the proof. On abend, exit 16, as the
   harness `CEE3ABD` stub does.
2. **File format at the boundary.** *Default:* Java reads and writes the canonical fixed-width text (the
   harness unload format). It updates ACCTFILE by writing a full new file in key order, not by in-place VSAM
   REWRITE. Conversion to and from the target store is a Deploy concern.
3. **D1 and D2 follow-up.** *Default:* raise them as separate CRs after this migration. This CR keeps the
   current behaviour.
