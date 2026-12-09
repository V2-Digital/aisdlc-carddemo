# CR-1 Review — `CBACT04C` → Java 21

**Verdict: ready to merge.** Both golden scenarios match byte for byte, including SYSOUT and RC. The defects are preserved and pinned, and none of the protected paths changed. The findings below are non-blocking.

## What I ran

| Command | Result |
|---|---|
| `cd modernized/cbact04c && mvn -q verify` | exit 0. 18 tests, 0 failures (Abend 3, Characterization 7, DefectR1 1, GoldenEquivalence 2, Interest 3, Zoned 2) |
| `legacy/harness/golden.sh --check` | `OK - outputs match legacy/golden`, two runs byte-identical |
| `git diff baseline --stat -- legacy .github app` | empty |
| `pom.xml` dependencies | `junit-jupiter` (test scope) only. Plugins: Surefire and jar |

## Correctness against spec (spot-checked against `CBACT04C.cbl`)

- **Main loop and R1** (`Cbact04c.java:133-178` vs `.cbl:188-221`): the break logic, the first-time flag and the total reset match. The last account is not rewritten. ✔
- **Interest**: exact product ÷ 1200 → `DOWN` to scale 2 → high-order fit to S9(9)V99 (`:169-171`). This matches COMPUTE without ROUNDED or SIZE ERROR. ✔
- **Balance update**: `encode(bal+total, 12, 2)` drops high-order digits, matching `ADD` without SIZE ERROR. Both cycle fields are set to `00000000000{` and all other bytes are copied (`Records.java:294-301`). ✔
- **Offsets**: the code uses cycle credit/debit 78/90 and group 112. I recomputed these from `CVACT01Y.cpy` and they are **correct**. The spec table is wrong (see F2).
- **Rate lookup**: real group key first, then `DEFAULT   `, with the same SYSOUT text and the same abend text. ✔
- **Open order and messages**: same order as COBOL (TCATBAL, XREF, DISCGRP, ACCT). `START OF EXECUTION` is displayed before the opens, as in COBOL. ✔
- **Transaction layout**: 350 bytes, offsets asserted in `CharacterizationTest:144-154`. The `suffix % 1_000_000` wrap mirrors 9(6). ✔

## Do the tests prove equivalence?

Yes. `GoldenEquivalenceTest` reads the expected bytes directly from `legacy/golden/…`, and nothing is regenerated. `InterestTest#goldenCasesWhereHalfUpWouldDiffer` checks all 50 golden TRANSACT amounts against truncation, and asserts that half-up would differ for at least one. `DefectR1Test` compares account 050 before and after on golden data. The synthetic tests check literal expected values, not values computed by the code under test.

## Findings

1. **should-fix**: `modernized/cbact04c/README.md` is missing. Plan item 7 asked for one, with run instructions and the list of preserved defects. Operations needs it for the container hand-off. Suggestion: add usage (`java -jar target/cbact04c.jar 2022071800 IN OUT --now=…`), DD → file name mapping, exit codes, and R1–R7.
2. **should-fix**: `spec.md`, "Fields used" table, has wrong ACCTFILE offsets. CYC-CREDIT/DEBIT are **78/90**, not 76/88, and GROUP-ID is **112**, not 110. Code and tests are right. Suggestion: correct the spec so future readers (and the CR-2 author) don't port the wrong numbers.
3. **should-fix (operational)**: in `Cbact04c.java:193` and `Main.java:246`, the default clock is UTC, but COBOL `CURRENT-DATE` is **local** time. In production, TRAN-ORIG/PROC-TS will shift by the mainframe's UTC offset unless the caller passes `--now`. This matches the approved spec (R7), so it is not a code bug. Suggestion: a human confirms UTC is acceptable for downstream consumers, or the default switches to `Clock.systemDefaultZone()` with `TZ` set in the container.
4. **nit**: `Cbact04c.java:115` drops the status that COBOL appends to the XREF open error (`DISPLAY 'ERROR OPENING CROSS REF FILE' XREFFILE-STATUS`, `.cbl:263`). COBOL prints `ERROR OPENING CROSS REF FILE35`. Only the abend path is affected, and no golden data covers it. Suggestion: append `"35"` to the message.
5. **nit**: `Zoned.java:331-334` handles a non-digit, non-overpunch last byte (e.g. a blank numeric field) badly. `last - '0'` goes negative and `BigInteger` throws `NumberFormatException`, so the process dies with a stack trace and exit 1 instead of RC 16. Suggestion: turn this into an `AbendException`, or leave it and document it. COBOL behaviour on bad data is undefined anyway.
6. **nit**: `Main.java:247-261` silently ignores unknown arguments, and a malformed `--now` throws an uncaught exception. Suggestion: reject unknown arguments with exit 2 and validate that `--now` is 16 digits.
7. **nit**: `Records.java:11` defines `TRAN_LEN` but nothing uses it. Either assert the built record length against it or remove it. `Zoned.java:340` uses a fully qualified `java.math.RoundingMode` where an import would fit the file's style.
8. **nit**: the tests depend on the `repo.root` system property that Surefire sets (`Fixtures.java:247`). Running them from an IDE fails with an NPE. Suggestion: fall back to `Path.of("../..")`.

## What a human should look at before merging

- **Defect decisions (Q3)**: R1 (the last account's interest and cycle reset are lost every night) and R2 (truncation under-charges) affect customer balances. Open the follow-up CRs; this PR intentionally keeps both.
- **Timestamp time zone (F3)**: decide UTC or local before the container goes live.
- **R6 (several cards per account)**: "first in file order" is a reasoned assumption, tested only in Java. It is plausible because BLDINDEX builds the AIX in primary-key order, which is the same order as the unloaded file. No golden or COBOL evidence covers it.
- **Abend paths (AC 8)**: checked in Java against COBOL source text only, never run on the COBOL harness.
- Fix the spec offsets (F2) and add the README (F1), here or in a quick follow-up.
