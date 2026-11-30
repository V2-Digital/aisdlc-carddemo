# CR-1 Plan: `CBACT04C` in Java 21

Behaviour: [spec.md](spec.md). Background: [intent.md](intent.md).

## Files (in order)

All Java files are under `modernized/cbact04c/`:

1. `pom.xml`: Java 21, JUnit Jupiter 5.x, Surefire. No other dependencies. Builds a runnable jar with a `Main-Class` manifest.
2. `src/main/java/carddemo/cbact04c/Zoned.java`: overpunch decode/encode with fixed digits and scale, plus modulo-10ⁿ truncation.
3. `.../RecordFile.java`: read and write canonical text (strip CR, pad or truncate to LRECL, LF out).
4. `.../Cbact04c.java`: rules 1-8 and the error paths. The constructor takes the input and output dirs, the parm, a `Clock`, and a `PrintStream` for SYSOUT. `run()` returns the RC.
5. `.../Main.java`: the CLI args from spec, the `--clock` parse, and `System.exit(rc)`.
6. `src/test/java/...`: the tests in the spec's AC table. Fixtures are small inline records written to `@TempDir`.
7. `modernized/cbact04c/README.md`: build/run commands and the preserved-defects list (5 lines).
8. `legacy/tests/cbact04c_characterization.sh`: runs the **COBOL** via `run.sh` with `INPUT_DIR` on crafted inputs, to settle R1 and R2 as facts:
   - a negative balance, so we see the sign of the result;
   - a missing xref, so we see the partial-output state;
   - a missing DEFAULT rate.

   Each expected output is captured once and asserted in the Java tests.

## Test strategy

- **Equivalence.** `GoldenEquivalenceTest` runs `Cbact04c` in-process with parm `2022071800` and clock `2022071800000000`. It byte-compares TRANSACT, ACCTFILE, SYSOUT and RC against:
  - `legacy/golden/CBACT04C` (inputs from `app/data/ASCII`, mapped DD → file as in `run.sh:50-51`);
  - `legacy/golden/CBACT04C-after-CBTRN02C` (same inputs, with ACCTFILE and TCATBALF from `golden/CBTRN02C`).
- **Characterization and unit tests.** These cover each AC 5-10 plus `ZonedTest`, per the spec table.
- **Commands.**
  ```sh
  cd modernized/cbact04c && mvn -q verify
  legacy/tests/cbact04c_characterization.sh       # COBOL facts for edge cases
  legacy/harness/golden.sh --check                # unchanged legacy still matches golden
  # CLI smoke test: run the jar on stock inputs, then diff against golden
  ```

## Top risks

| # | Risk | Mitigation |
|---|---|---|
| R1 | Negative-zero sign, and the truncation direction for negatives, differ from GnuCOBOL | Get the actual bytes from the COBOL characterization script. Pin them in `ZonedTest` |
| R2 | Abend partial-output semantics: ACCTFILE rewrites already happened (KSDS) and TRANSACT holds the written records | Measure with the script. Java writes the same partial state on the RC 16 path |
| R3 | Input quirks: CR endings and short records | `RecordFile` normalises. The golden stock test exercises both |
| R4 | Xref alternate key with duplicate account ids | No duplicates in the sample data. Take the first in card order. Flag it, don't over-engineer |
| R5 | Open-status text and code for a missing file (`35`) | Taken from the code. Cover with one error-path test, and confirm via the script |

## Effort estimate (agent)

- Build: about 20 min.
- Tests, including the characterization script: about 15 min.
- Total: about 35 min.
