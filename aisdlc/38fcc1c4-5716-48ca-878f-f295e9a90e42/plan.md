# CR-1 Plan: `CBACT04C` → Java 21

Spec: [spec.md](spec.md) · Intent: [intent.md](intent.md)

## Files (in order)

All under `modernized/cbact04c/`. Package `com.carddemo.cbact04c`.

1. `pom.xml`: Java 21, JUnit Jupiter 5.x, Surefire. Jar manifest `Main-Class`. No other dependencies.
2. `src/main/java/.../Zoned.java`: overpunch decode/encode with signed BigDecimal, scale, and digits, including mod-10^n truncation (D4).
3. `src/main/java/.../Records.java`:
   - fixed-width parse/format for the TCATBALF, XREF, DISCGRP, ACCOUNT and TRAN fields in spec;
   - ACCOUNT edits patch bytes in place, so all other bytes pass through untouched.
4. `src/main/java/.../Datasets.java`: reads a DD file (strip CR, pad to LRECL) and writes LRECL+LF lines. Resolves paths from `DD_<NAME>`.
5. `src/main/java/.../InterestCalc.java`:
   - the R1-R8 loop, with SYSOUT going to an injected `PrintStream`;
   - the clock is an injected `Supplier<LocalDateTime>`;
   - abends throw `AbendException`.
6. `src/main/java/.../Main.java`:
   - reads env and PARM, and builds the clock from `CARDDEMO_CURRENT_DATE` / `COB_CURRENT_DATE` / UTC;
   - maps `AbendException` to stderr `CEE3ABD: ABEND U0999` + exit 16.
7. `src/test/java/...`: `GoldenEquivalenceTest`, `InterestTest`, `RateLookupTest`, `AbendTest`, `ZeroRateTest`, `DefectTest`, `ZonedTest`. They use synthetic records built in temp dirs.
8. `modernized/cbact04c/README.md`: how to run, the env vars, and the preserved defects D1–D7 (linking spec).

No COBOL changes, so there are no new `legacy/tests/*.sh`.

## Test strategy

- **Equivalence (AC1-3):**
  - JUnit runs `InterestCalc` against the golden scenarios `CBACT04C` and `CBACT04C-after-CBTRN02C`;
  - inputs: `app/data/ASCII` (resolved the way `run.sh` maps DD → sample file) and, for scenario 2, `legacy/golden/CBTRN02C/{ACCTFILE,TCATBALF}.txt`;
  - it byte-compares `TRANSACT.txt`, `ACCTFILE.txt`, `SYSOUT.txt` and RC.
- **Characterization/unit tests (AC4-9):** as mapped in spec. They pin D1–D4 explicitly, so a later fix fails these tests on purpose.
- **End-to-end CLI check:** run the jar against the golden files and `diff`.
- **Commands:**
  ```sh
  cd modernized/cbact04c && mvn -q verify
  # CLI check, scenario 2 (DD_* env wired to sample/golden inputs, output to /tmp/j2)
  diff /tmp/j2/TRANSACT.txt ../../legacy/golden/CBACT04C-after-CBTRN02C/TRANSACT.txt
  diff /tmp/j2/ACCTFILE.txt ../../legacy/golden/CBACT04C-after-CBTRN02C/ACCTFILE.txt
  legacy/harness/golden.sh --check      # legacy still green, golden untouched
  git diff --exit-code legacy/golden legacy/harness .github
  ```

## Top risks

| Risk | Mitigation |
|---|---|
| DD→sample-file mapping differs from `run.sh` | Read `run.sh` and copy its mapping exactly into the test helper. |
| Truncation or sign edge cases (negative, −0) | Use BigDecimal `RoundingMode.DOWN`, normalise −0 to `{`, and add unit tests for negatives and zero. |
| SYSOUT drift (trailing spaces, order of MISSING lines) | Byte-compare against both golden SYSOUTs. Records are printed raw at 50 bytes. |
| Timestamp hundredths/format | Use a frozen clock in tests, a unit test for the `hh0000` format, and a single formatter. |
| Untouched ACCTFILE bytes altered | Patch byte ranges in place, never reformat the whole record. Golden byte-compare covers this. |

## Effort

About **25 min** build+test: 15 min code, 10 min tests and the golden diff.
