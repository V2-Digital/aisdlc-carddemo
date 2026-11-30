# CR-1 Test report — CBACT04C → Java 21

**Result: green.** 23 tests, 0 failures. Golden check OK. 1 fix iteration (of 5).

## Commands and results
| Command | Result |
|---|---|
| `mvn -q -f modernized/cbact04c test` | 23 run, 0 fail (Zoned 4, Interest 5, GoldenEquivalence 2, Defect 7, Abend 5) |
| `mvn -q -f modernized/cbact04c package` + `CARDDEMO_CURRENT_DATE=2022071800000000 java -jar … 2022071800 <in> /tmp/cout` | RC 0; `diff -r /tmp/cout legacy/golden/CBACT04C` clean |
| `legacy/harness/golden.sh --check` | OK, legacy outputs unchanged |

## Golden equivalence (byte-for-byte, `assertArrayEquals`)
| Scenario | TRANSACT | ACCTFILE | SYSOUT | RC |
|---|---|---|---|---|
| `CBACT04C` (stock) | 50 records, identical | 50, identical | 152 lines, identical | `0`, identical |
| `CBACT04C-after-CBTRN02C` | identical | 50, identical | 302 lines, identical | `0`, identical |

After posting: 49 of 50 ACCTFILE records change; account `00000000050` is identical to `golden/CBTRN02C` (R1).

## Characterization tests (preserved defects)
- R1 `r1_lastAccountIsNeverRewritten`; R2 `r2_blankGroupId…`; R3 `r3_zeroAmountInterest…`
- R4 `r4_interestIsTruncatedNotRounded`, plus mod 10^9 (monthly) and mod 10^10 (balance) overflow in `InterestTest`
- R5 `r5_discgrpOpenErrorSaysDalyRejects`
- Others: zero rate writes no transaction, empty TCATBAL leaves ACCTFILE unchanged.

## Fix iteration
1. **Real bug found by the overflow tests:** `Cbact04c` called `Zoned.fit(…, 9, 2)` for `S9(9)V99`, so only 7 integer digits survived. Now `fit(…, 11, 2)`. Without the fix, large monthly interest and the running total were wrongly wrapped. It doesn't show on golden data. The other two failures were wrong expected values in my fixtures.

## Not covered / left for humans
- R7 (several cards per account) is not tested. The first in file order is used.
- Abend partial-ACCTFILE behaviour deliberately differs from VSAM (Q3 default).
- No COBOL changed, so no `legacy/tests/*.sh` was added.
- Nothing failing.
- Flag for a separate decision: defects R1–R4 (R1 is the most serious: the last account's interest is never posted to its balance).
