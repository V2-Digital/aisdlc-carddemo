# CR-1 Test report — CBACT04C → Java 21

**Result: green. 18/18 JUnit tests pass, golden check passes, no fix iterations needed on the production code.**
(Test-code fixes: 2 rounds of wrong fixture/expectation in my own new tests; no change to `src/main`.)

## Commands and results

| Command | Result |
|---|---|
| `cd modernized/cbact04c && mvn -q verify` | exit 0, 18 tests, 0 failures, `target/cbact04c.jar` built |
| `legacy/harness/golden.sh --check` | `OK - outputs match legacy/golden` |
| `git diff --stat baseline -- legacy/golden legacy/harness .github` | empty |
| Cross-check vs real COBOL (not committed): same synthetic input via `INPUT_DIR=… legacy/harness/run.sh CBACT04C` and via the jar | TRANSACT, ACCTFILE, SYSOUT byte-identical; RC 0 / 0 |

Dependencies: JUnit 5 (test scope) only.

## Tests by acceptance criterion

| AC | Test | Evidence |
|---|---|---|
| 1 | `mvn -q verify` | passes on Java 21 |
| 2, 4 | `GoldenEquivalenceTest#stock` | TRANSACT 50×350, ACCTFILE 50×300, SYSOUT 152 lines, RC 0: all byte-identical to `legacy/golden/CBACT04C` |
| 3, 4 | `GoldenEquivalenceTest#afterCbtrn02c` | TRANSACT 50, ACCTFILE 50, SYSOUT 302 lines, RC 0: byte-identical to `…-after-CBTRN02C` |
| 5 | `InterestTest` | 50 golden amounts match truncation, and the test asserts that some of them would differ under half-up. Also covers 100.50 → 1.25 (half-up 1.26) and negative −100.50 → −1.25 (toward zero) |
| 6 | `DefectR1Test` | acct `00000000050` output == input (balance stays `00000019458G`), while `2022071800000050` charges `0000000187G`. Acct 49 is updated, as a contrast |
| 7 | `CharacterizationTest` | group hit used before DEFAULT; DEFAULT fallback + SYSOUT lines; zero rate → no transaction, counter not advanced, cycle fields zeroed; suffix runs across accounts; desc/filler/merchant fields are spaces; first xref card wins (R6) |
| 5/R5 | `CharacterizationTest`, `ZonedTest` | `DALY REJECTS FILE` message; balance overflow drops high-order digits |
| 8 | `AbendTest` | missing account, missing xref and missing DEFAULT rate each give RC 16, `ABENDING PROGRAM` and the expected status lines |
| 9 | golden check + empty diff | see above |

Test counts: AbendTest 3, CharacterizationTest 7, DefectR1Test 1, GoldenEquivalenceTest 2, InterestTest 3, ZonedTest 2.

## Not covered / for a human

- **No new COBOL tests**: the change is a rewrite, so `legacy/tests/` is untouched (per plan).
- **Spec error**: the spec table lists cycle credit/debit at offsets 76/88. The real offsets are 78/90 (`Records.java`, confirmed by golden). The code is right; the spec text should be corrected.
- **R6 (several cards per account)** is covered by a Java unit test only. No golden or COBOL cross-check exists for it.
- **Abend paths** (AC 8) are Java-only. They were not run against COBOL, and the exact SYSOUT text comes from code reading.
- **Wall-clock timestamps (R7)**: byte-identity holds only with the fixed clock, as designed.
- **Defect follow-ups** (R1 last account never updated, R2 truncation) are preserved and pinned. They still need separate business decisions.
