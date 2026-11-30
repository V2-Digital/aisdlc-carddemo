# CR-1 Review: `CBACT04C` → `modernized/cbact04c/`

**Verdict: ready to merge.** Both golden scenarios match byte for byte, and so does an extra overflow scenario run through the real COBOL. All AC 1-8 are covered, the protected paths are untouched, and the findings below are not blockers.

## Evidence (run by the reviewer)

| Check | Result |
|---|---|
| `mvn -f modernized/cbact04c test` | 23 tests, 0 failures (Abend 5, Defect 7, Golden 2, Interest 5, Zoned 4) |
| CLI jar on stock inputs, `CARDDEMO_CURRENT_DATE=2022071800000000`, then `diff -r` against `legacy/golden/CBACT04C` | identical (TRANSACT, ACCTFILE, SYSOUT, RC) |
| `legacy/harness/golden.sh --check` | OK, two runs byte-identical |
| `git diff baseline -- legacy .github` | empty |
| pom dependencies | `junit-jupiter` (test scope) only, plus the surefire and jar plugins |
| **Extra:** a synthetic overflow input run through both COBOL (`INPUT_DIR=… run.sh CBACT04C`) and Java | all 4 outputs byte-identical (see note below) |

The overflow input covers three cases:

- monthly `999999999.99 × 9999.99 / 1200`, which becomes `3333249999A`;
- a balance that overflows on rewrite;
- a rate-0 last account (R1).

The tests do not prove overflow by themselves (see F1), so the reviewer checked it against the real COBOL.

## Findings

1. **should-fix**, `InterestTest.java:58-66`: the expected value in `monthlyOverflowDropsHighOrderDigitsModulo1e9` is built with the same `BigDecimal` + `remainder` logic as `Zoned.fit`. That makes the test close to a tautology. *Suggestion:* hard-code the literal that COBOL produced, `3333249999A`. The reviewer's harness run confirms it.
2. **should-fix (performance)**, `Cbact04c.java:70-72`: the XREF lookup scans the whole xref list once per account, O(accounts × cards). That is fine for 50 records but quadratic at production volume. *Suggestion:* build a `Map<acctId, card>` once, using `putIfAbsent` so the first record in file order still wins (R7).
3. **nit**, `Cbact04c.java:47-49`: if the ACCTFILE or DISCGRP input has duplicate keys, `TreeMap.put` keeps the last record. A KSDS cannot hold duplicate primary keys, so this only matters for malformed text input. *Suggestion:* use `putIfAbsent` or fail fast, and document the choice.
4. **nit**, `Cbact04c.java:89-91` and `Zoned.java:28`: a non-numeric zoned field throws `NumberFormatException`. Malformed I/O throws `IOException`. Either one escapes `run()` with no `SYSOUT.txt` or `RC.txt` and exit code 1, not 16. *Suggestion:* catch unexpected exceptions in `main` and exit 16, so the scheduler sees an abend.
5. **nit**, `Cbact04c.java:154`: a `CARDDEMO_CURRENT_DATE` value shorter than 16 characters silently falls back to the system clock. A malformed value crashes. *Suggestion:* reject a set-but-invalid value with a usage error.
6. **nit**, `AbendTest`: the tests do not check the `CEE3ABD: ABEND U0999` stderr line from spec rule 8. *Suggestion:* capture `System.err` in one test.
7. **nit**: there are two small deviations from the plan, both harmless:
   - the package is `com.v2.carddemo.cbact04c`, not `com.carddemo.cbact04c`;
   - `run()` takes no `PrintStream`, because SYSOUT is buffered and written at the end.
8. **nit**, `Cbact04c.java:113-117`: on an open failure, the status is hard-coded to `35`. That is correct for a missing file. An unreadable file that does exist would show a different status on z/OS. It is acceptable and not covered by golden.

Sign handling looks correct:

- `encode` never writes `}` for zero;
- `fit` keeps the sign after the modulo;
- the divide uses `RoundingMode.DOWN` on the exact product, which matches the COBOL truncation;
- the account rewrite is mod 10^10, verified.

The code is compact, readable and has no dead code.

## What a human should look at before merging

- **The preserved defects are now pinned in Java, so decide on R1-R5 separately.** R1 matters most: the last account of every run is never rewritten, and its interest transaction is still posted. On real data, that account's balance and cycle totals drift every night.
- **Q3 behaviour change on abend.** Java writes no TRANSACT or ACCTFILE. COBOL/VSAM leaves partial rewrites committed. Confirm that operations' rerun procedure does not rely on the partial state.
- **Production volume.** Fix F2 before running this on real data volumes.
- Optionally ask for F1 and F4 in a follow-up. Neither changes the outputs.
