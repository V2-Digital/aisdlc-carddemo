# Test report — CR-1 (CBACT04C → Java 21)

Run `fdf8c0dc-acfe-4d16-b054-b415ad53c9ea` · Stage: Test · **Result: all green, 2 fix iterations (test bugs only).**

## Commands and results

| Command | Result |
|---|---|
| `cd modernized/cbact04c && mvn -q verify` | pass, 16 tests, 0 failures |
| `legacy/tests/cbact04c-synthetic.sh` | exit 0 (Java == COBOL on 4 scenarios) |
| `legacy/harness/golden.sh --check` | OK, outputs match `legacy/golden` |

Dependencies: JUnit Jupiter 5.11.4 (test) and Surefire/jar plugins only.

## Equivalence (AC 2, 3)

`GoldenTest` runs the Java program in-process (`--parm 2022071800`, now `2022071800000000`).

| Scenario | TRANSACT | ACCTFILE | SYSOUT | RC |
|---|---|---|---|---|
| `CBACT04C` (stock) | 50 records, identical | 50, identical | 152 lines, identical | 0 |
| `CBACT04C-after-CBTRN02C` | 50, identical | 50, identical | 302 lines, identical | 0 |

That is 100 transactions, 100 account records and 454 SYSOUT lines compared byte for byte, with 0 diffs.

## Characterization and unit tests (AC 4–8)

- **D2** `d2_truncatesNotRounds`: all 50 amounts equal `bal×15/1200` truncated. 28 differ from the rounded value.
- **D1** `d1_lastAccountNotRewritten_butItsInterestIsCharged`: account 50 is unchanged, and its tran `2022071800000050` is 18.77. 49 of 50 accounts changed.
- **D3** `d3_stockDataAlwaysFallsBackToDefault`: 50 `DISCLOSURE GROUP RECORD MISSING` lines on stock data.
- `zeroRateWritesNoTransaction`, `groupHitUsesAccountGroupRate`: group hit gives 0.16 for 100.00 at 2%, truncated, with no MISSING lines.
- `AbendTest`: missing account, xref and DEFAULT rate each give rc 16, the expected SYSOUT tail, the stderr abend line, and no output files.
- `ZonedTest` covers all 20 sign chars, −0 written as `{`, and high-order truncation. `RecordIoTest` covers LF, trailing spaces, CR stripping and LRECL.

## COBOL cross-check on synthetic data (R1)

`legacy/tests/cbact04c-synthetic.sh` runs the real COBOL via the harness, then the Java jar, on fixtures in
`legacy/tests/cbact04c-synthetic/`.

- `ok` covers a negative balance, a −0 balance, a non-DEFAULT group hit, 2 non-zero categories for one account,
  a zero-rate category and the last-account defect. TRANSACT, ACCTFILE, SYSOUT and RC are identical to COBOL.
- `missing-xref`, `missing-account` and `missing-default` all give rc 16 in both. SYSOUT is identical, and Java
  writes no outputs.

## Iterations

1. Test bugs: wrong amount offset (132–143), a wrong expectation (0.16, not 1.66), and a bad group-hit fixture. No
   production code changed.
2. The first synthetic fixture included a duplicate xref acct-id. The harness cannot load it (BDB file status 22),
   so the fixture was removed.

## Not verified / for a human

- **D9** (non-unique AIX, first card): not testable against COBOL, because the harness rejects duplicate alternate
  keys. Java takes the first card in card-number order. This is unverified.
- **Abend side effects:** on abend Java writes nothing, while VSAM keeps earlier REWRITEs (spec rule 8, a
  documented deviation). The `missing-*` scenarios compare only SYSOUT and RC, not partial ACCTFILE state.
- The build notes record that the spec's offsets for cycle credit, cycle debit and group id were 2 bytes low. The
  code uses the copybook-derived offsets (78 / 90 / 112), and the golden and COBOL comparisons confirm them.
- Defects D1, D2, D3, D5 and D7 are preserved and need separate decisions.
