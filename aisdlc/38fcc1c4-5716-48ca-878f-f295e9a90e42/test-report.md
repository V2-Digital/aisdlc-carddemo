# Test report — CR-1 (CBACT04C → Java 21)

**Result: green.** 25 JUnit tests pass, golden harness is green, and the CLI jar matches golden byte for byte. No COBOL changes, so there are no new `legacy/tests/*.sh`.

## Commands and results
| Command | Result |
|---|---|
| `cd modernized/cbact04c && mvn -q verify` | 25 tests, 0 failures |
| `legacy/harness/golden.sh --check` | OK (legacy outputs match golden) |
| `git diff --exit-code legacy/golden legacy/harness .github` | clean |
| CLI: `java -jar target/cbact04c.jar 2022071800` with `DD_*` env, both scenarios | `cmp` identical for TRANSACT, ACCTFILE and SYSOUT; rc 0 |

## Equivalence (AC1–3, 5, 9)
- `GoldenEquivalenceTest.stock`:
  - 50 TRANSACT records and 50 ACCTFILE records are byte-identical to `CBACT04C`.
  - SYSOUT is identical at 152 lines, and RC is 0.
- `afterPosting`:
  - Inputs are `legacy/golden/CBTRN02C/{ACCTFILE,TCATBALF}.txt`.
  - 50 TRANSACT records and 50 ACCTFILE records are byte-identical to `CBACT04C-after-CBTRN02C`.
  - SYSOUT is identical at 302 lines, and RC is 0.
- `lastAccountNotWrittenBack_D1`:
  - Account `…050` keeps `00000019458G`.
  - Transaction `2022071800000050` has amount `0000000187G`.
  - Exactly 49 of 50 accounts changed.
- The clock is frozen in every test.

## Other tests (AC4, 6–8, D1–D6)
- `InterestTest`:
  - 0.40 → 0.00, where half-up rounding gives 0.01.
  - 99.99 → 1.24, where half-up rounding gives 1.25.
  - Negatives truncate toward zero.
  - −0 is written as `{`.
  - Multiple categories accumulate in one rewrite.
  - The timestamp `hh0000` format and the record layout are checked.
- `RateLookupTest`: a group miss prints the two lines and uses the DEFAULT rate. A group hit uses the group rate with no miss lines. A missing DEFAULT gives exit 16 and the exact error lines.
- `AbendTest`: a missing account, a missing xref and a missing input file each give exit 16 with the legacy lines.
- `ZeroRateTest`: a zero rate gives no transaction and consumes no suffix. The account is still rewritten with its cycle fields zeroed.
- `DefectTest`:
  - D1: the last account is not rewritten.
  - D3: suffix wrap.
  - D4: overflow of both curr-bal and monthly interest drops the high-order digits.
  - D5: a blank group always falls back to DEFAULT.
  - D6: a short PARM is space-padded.
- `ZonedTest`: codec round-trip and overpunch characters.

## Iterations
Fix iterations: **1 of 5**.
- First run: 4 test failures out of 25, all in my new tests. Golden equivalence passed first time.
- The failures were wrong expectations in my synthetic fixtures. A zero-balance account still posts a 0.00 transaction, and the `std()` helper's DEFAULT rate shadowed later ones.
- I fixed the tests. The production code is unchanged.

## Caveats
- **D3 wrap:** the unit test pins the modulo arithmetic only (`(999999+1) % 1000000 == 0`) and the `%06d` formatting. It does not run 1M transactions through `InterestCalc`.
- **Open-failure status codes:** a missing input file prints a generic status `NNNN0035`. The exact legacy status isn't verifiable in the harness. This was noted in `build.md`.
- **D6 short PARM:** this diverges from the mainframe, which gives garbage. It can't be compared against the harness.
- **Spec offsets:** the build stage corrected the ACCTFILE offsets in spec.md. The spec still lists the old values (56/68/102), so someone should update it.
- **Decisions for a human:** D1–D7 are preserved and need a separate decision. D1 is the most impactful: interest is posted but the last account's balance never moves.
