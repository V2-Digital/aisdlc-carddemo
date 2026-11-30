# CR-1 Test report — CBACT04C → Java 21

**Result: all green. 0 fix iterations needed on the Java code** (5 of my own new tests failed first run because of wrong offsets/expected values in the tests; the program was right).

## Commands and results

| Command | Result |
|---|---|
| `cd modernized/cbact04c && mvn -q verify` | pass; 18 tests, 0 failures (`GoldenEquivalenceTest` 2, `BehaviourTest` 12, `ZonedTest` 4) |
| `legacy/harness/golden.sh --check` | OK, outputs match golden, two runs byte-identical |
| `bash legacy/tests/cbact04c_characterization.sh` | 8/8 checks ok (COBOL run on crafted inputs) |
| CLI smoke: `java -jar target/cbact04c.jar … --clock 2022071800000000` on stock data | TRANSACT, ACCTFILE, SYSOUT cmp-identical to `golden/CBACT04C`; exit 0 |

## Equivalence (AC 2–4)

| Scenario | TRANSACT | ACCTFILE | SYSOUT | RC |
|---|---|---|---|---|
| `CBACT04C` | 50 records, byte-identical | 50, byte-identical | 152 lines, byte-identical | 0 |
| `CBACT04C-after-CBTRN02C` | 50, byte-identical | 50, byte-identical | 302 lines, byte-identical | 0 |

Diffs: none.

## Acceptance coverage

- AC5 truncation: `truncates` (1164.87 × 15% → `0000000145F`), `negativeBalanceTruncatesTowardZero`.
- AC6 rate lookup: `groupSpecificRateIsUsedWithoutFallback`, `missingGroupFallsBackToDefaultAndPrintsTwoLines`, `missingDefaultRateAbends` (RC 16).
- AC7: `zeroRateWritesNoTransactionButAccountIsUpdated`.
- AC8 / D1: `lastAccountDefectLastAccountNotUpdated`.
- AC9: `transactionFormat` (ID, timestamps, spaces). **Gap: the 10⁶ suffix wrap is not tested** (a million records); logic is `(n+1) % 1_000_000`, reviewed only.
- AC10: `accountNotFound`, `xrefNotFoundKeepsPartialOutput`, `missingDiscgrpFileUsesMisleadingMessage` (F4, status 0035), plus the DEFAULT miss.
- `ZonedTest`: all 20 overpunch digits, `{` for +0, overflow modulo.
- Empty TCATBALF: `emptyTcatbalWritesNothing`.

## COBOL facts settled (plan R1/R2), fixtures in `legacy/tests/cbact04c_characterization/`

- R1: balance −1000.05 at 15% → `0000000125}` (−12.50, truncated toward zero). A zero amount is `0000000000{` (never negative zero).
- R2: on abend (RC 16) the harness exports no outputs, so partial-output state is **not observable** for COBOL. Java writes partial TRANSACT/ACCTFILE on abend (spec); this is untested against COBOL and is a harmless difference.
- Missing xref and missing DEFAULT: SYSOUT tails match the Java strings exactly (asserted in both the script and `BehaviourTest`).

## Not covered / for humans

- Missing-file open path (status 35) is checked only in Java; the harness cannot produce it.
- Account 3-style overflow of `S9(10)V99` balance is covered only at `Zoned` level.
- Defects D1, D2, D3, F1, F2, F4, F5 are preserved and flagged for separate decisions; nothing was fixed.
- Nothing left failing.
