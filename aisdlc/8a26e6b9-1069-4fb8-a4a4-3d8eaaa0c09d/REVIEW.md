# CR-1 Review: `CBACT04C` in Java 21

**Verdict: ready to merge.** Both golden scenarios are byte-identical, and the checks compare directly against `legacy/golden/`. No blockers. The two should-fix items are on error and edge paths that golden doesn't exercise. They could be fixed in this PR or a follow-up.

## What I ran (reviewer session)

| Check | Result |
|---|---|
| `mvn -q verify` (modernized/cbact04c) | pass. 18 tests: Golden 2, Behaviour 12, Zoned 4 |
| `legacy/tests/cbact04c_characterization.sh` | 8/8 ok, run against the real COBOL |
| `legacy/harness/golden.sh --check` | OK. Two runs byte-identical |
| CLI jar on stock data, clock `2022071800000000` | TRANSACT, ACCTFILE and SYSOUT `cmp`-identical to `golden/CBACT04C`. rc 0 |
| `git diff baseline -- legacy/golden legacy/harness .github` | empty (untouched) |
| Dependencies | JUnit Jupiter 5.10.2 (test scope), Surefire, jar plugin. Nothing else |

The equivalence test is genuine. `GoldenEquivalenceTest` reads the expected bytes straight from `legacy/golden/<scenario>/` with `assertArrayEquals`. No expectations were regenerated. The characterization values (−12.50 → `0000000125}`, +0 → `{`, SYSOUT tails) come from COBOL runs and match the Java asserts.

## Findings

1. **should-fix: XREF open error message drops the status.** `Cbact04c.java:66`. COBOL `CBACT04C.cbl:263` is `DISPLAY 'ERROR OPENING CROSS REF FILE' XREFFILE-STATUS`, so it prints `ERROR OPENING CROSS REF FILE35`. Java prints `ERROR OPENING CROSS REF FILE` (I confirmed this by running the jar without XREFFILE.txt). This breaks AC10 ("the same message"). Fix: pass `"ERROR OPENING CROSS REF FILE35"` for XREFFILE, or add a flag that appends the status, and add a test. The harness can't produce status 35, so this was checked against the source only.
2. **should-fix: the AC9 suffix wrap at 10⁶ is untested.** `Cbact04c.java:183`. Spec AC table row `TransactionFormatTest` lists "wrap at 10⁶", and the test report admits the gap. Fix: add a package-private hook to seed `tranSuffix`, for example a setter used only by tests. Then assert that seed 999999 gives IDs `…999999` then `…000000`.
3. **nit: no TRANSACT open error path.** `Cbact04c.java:77-80`. COBOL opens TRANSACT up front (`:309-318`, `ERROR OPENING TRANSACTION FILE`). In Java, an unwritable output dir throws `IOException`, which gives a stack trace and exit 1 instead of RC 16. Low impact in a container. Consider catching it and mapping it to the COBOL message and RC 16.
4. **nit: odd-length CLI args are silently ignored.** `Main.java:241`. With `i + 1 < args.length`, a trailing flag like `--clock` with no value is dropped, and the run falls back to the system clock. Call `usage()` when `args.length` is odd.
5. **nit: the default clock is UTC.** `Main.java:240`. COBOL `CURRENT-DATE` is local time. This matches the spec, but it is an ops decision. See below.
6. **nit: spec/intent field positions are off.** The code is right. `spec.md` gives "group 105,10", but per `CVACT01Y.cpy` it is pos 113-122. `intent.md` gives cycle credit/debit at 71-94, but they are at 79-102. Java uses the correct offsets (`substring(112,122)`, `78..102`), and golden ACCTFILE equality confirms them. Correct the docs so CR-2 doesn't inherit the error.
7. **nit: test names differ from the spec's AC table.** `InterestTest`, `RateLookupTest` and the others are merged into `BehaviourTest`. Coverage is equivalent and each test maps clearly to an AC. Fine as is.
8. **nit: F5 is missing from the README.** `modernized/cbact04c/README.md`. The preserved-defects list leaves out F5 (PARM-LENGTH ignored). Add one line.

Checked and fine:
- Truncation uses `RoundingMode.DOWN` (toward zero).
- `S9(9)V99` modulo is applied to monthly and total interest, and `S9(10)V99` to the balance.
- Negative zero is written as `{`, which matches COBOL.
- D1 is preserved with a clear comment (`:153`).
- The rate-0 path still updates the account.
- The xref alternate key picks the first card in card order.
- No dead code of note.

## What a human should look at before merging

- **D1 and D2 are financially material and deliberately preserved.** With D1, the last account in each run gets an interest transaction but no balance update or cycle reset. On golden, that is account `00000000050`, charged 18.77. D2 truncates interest instead of rounding. Raise both as separate CRs for the business owner (intent Q2).
- **Partial output on abend (R2) is unverified against COBOL.** The harness exports nothing on RC 16. Java writes partial TRANSACT and ACCTFILE, as the spec says. Decide whether downstream jobs could ever consume these files after an RC 16.
- **Timezone.** Decide whether the container runs with a UTC clock or local time. This affects transaction timestamps when `--clock` is not passed.
- Decide whether findings 1 and 2 must be fixed before merge. Both are small.
