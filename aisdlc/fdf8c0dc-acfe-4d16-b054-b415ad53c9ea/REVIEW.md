# Review — CR-1: INTCALC (`CBACT04C`) in Java 21

Run `fdf8c0dc-acfe-4d16-b054-b415ad53c9ea` · Stage: Deploy · Independent reviewer (not the author; a human merges)

**Verdict: ready to merge.** Both golden scenarios are byte-identical, the real COBOL cross-checks the synthetic
edge cases, and no protected path changed. The findings below are should-fix and nit level, and none blocks.

## What I ran

| Command | Result |
|---|---|
| `git diff baseline --stat -- legacy/golden legacy/harness .github` | empty, so the protected paths are untouched |
| `cd modernized/cbact04c && mvn -q verify` | pass: 16 tests (Abend 3, Characterization 5, Golden 2, RecordIo 3, Zoned 3), 0 failures |
| `legacy/tests/cbact04c-synthetic.sh` | exit 0. `ok` rc 0/0; `missing-xref`, `missing-account`, `missing-default` rc 16/16 |
| `legacy/harness/golden.sh --check` | OK, outputs match `legacy/golden` |

## Correctness vs spec

- **Interest** (`Cbact04c.java:187-190`): exact multiply, then `divide(1200, 2, DOWN)`, then reduce mod 10^9. This
  truncates toward zero, as spec rule 5 and D2 require.
- **Account update** (`Records.java:34-38`): I checked the offsets against `CVACT01Y.cpy`. CURR-BAL is @12, cycle
  credit @78, cycle debit @90 and group @112. The other bytes are kept.
- **D1** is preserved: there is no update after the loop (`Cbact04c.java:152,196`).
- **D9**: the first card in card-number order is used (`:139-140`).
- **Signs** (`Zoned.java`): the codec writes zero as `{` and negatives with `}`/`J-R`. Overflow wraps silently
  (D7). The negative and −0 inputs in the synthetic `ok` fixture match COBOL.
- **The tests prove real equivalence**:
  - `GoldenTest` compares Java output with the committed `legacy/golden/*` files: 100 transactions, 100 account
    records and 454 SYSOUT lines.
  - The synthetic script gets its expected values by running the COBOL harness, not by hand calculation.
  - No expectations were regenerated from the Java output.

## Findings

1. **should-fix**: `spec.md`, Files table. The spec gives cycle credit/debit at 76/88 and group at 110. The code
   correctly uses 78/90/112, and `build-notes.md` records this. Correct the approved spec so it no longer
   contradicts the code.
2. **should-fix**: `Cbact04c.java:79-80`. Output writes are not atomic. With `ACCTFILE=<in>` and no `:<out>`
   (allowed by `:60`), a crash mid-write corrupts the account master. A failure between the TRANSACT write and the
   ACCTFILE write leaves a partial result with exit ≠ 16. Write to temp files, then `Files.move(..., ATOMIC_MOVE)`.
   Or require a distinct `:<out>`.
3. **should-fix**: `Cbact04c.java:79`. A TRANSACT open/write failure (for example, an unwritable path) gives a
   Java stack trace and exit 1. COBOL gives `ERROR OPENING TRANSACTION FILE` + abend (`CBACT04C.cbl:318`). Catch
   the IOException and route it through `abend()` with that message.
4. **should-fix**: `Cbact04c.java:126-127`. The open-error SYSOUT differs from COBOL.
   - COBOL appends the status to the XREF message: `DISPLAY 'ERROR OPENING CROSS REF FILE' XREFFILE-STATUS`
     (`:263`).
   - Java always prints `NNNN0035`.
   - No test covers these paths. Either match the text or record it as an accepted deviation, because SYSOUT
     parity is in scope (Q1).
5. **nit**: `Cbact04c.java:39-49,106`. Malformed CLI input gives raw exceptions instead of `usage()`. Cases are a
   missing value after a flag, `--dd` without `=`, and `--now` not 16 digits. Validate the input.
6. **nit**: `Zoned.java:321`. A non-numeric zoned field (spaces, for example) throws `NumberFormatException`, so
   the program crashes instead of making a controlled exit. It is not reachable on the golden data.
7. **nit**: `CharacterizationTest.java:127`. `!c.startsWith("", 0)` is always false, so it is dead code. Remove it.
   Also, `d2_truncatesNotRounds` checks the Java output, not `golden/.../TRANSACT.txt`. It is still sound, because
   `GoldenTest` makes the two identical. Reading the golden file directly would pin AC 4 on its own.
8. **nit**: `GoldenTest.java:88`. The `assertEquals` arguments are swapped (expected/actual).
9. **nit**: `Records.java:11` `TRAN_LEN` is unused. `Result.transact()/accounts()` are used only by tests. Either
   use `TRAN_LEN` in `tran()` as a length assert, or drop it.
10. **nit**: `Cbact04c.java:81`. SYSOUT is buffered and printed only at the end. Parity holds, but a container
    gets no streaming progress log. That is fine at 100 records; reconsider it for production volumes.

## What a human should look at before merging

- **Abend side effects (spec rule 8):** on abend, Java writes nothing. COBOL/VSAM keeps the REWRITEs done before the
  abend. Decide whether the downstream restart procedure depends on the partial update.
- **D9 is unverified:** the harness cannot load duplicate xref acct-ids, so the "first card" rule was never
  checked against COBOL. Confirm that production has one card per account, or accept the risk.
- **Clock:** the default `--now` is UTC, but the mainframe `CURRENT-DATE` is local time. The Deploy wiring should
  always pass `--now` explicitly (D6).
- **Preserved defects that need separate CRs:**
  - D1: the last account is not rewritten. Account 50 is charged 18.77, but its balance is not updated. This is
    real money.
  - D2: interest is truncated, not rounded.
  - D3: the wrong group field is used.
  - D5: the DISCGRP open-error text is wrong.
  - D7: overflow is silent.
- Fix finding 1 (the spec offsets) so that the approved spec matches the merged code.
