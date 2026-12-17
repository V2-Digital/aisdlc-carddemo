# Plan — CR-1: INTCALC (`CBACT04C`) in Java 21

Run `fdf8c0dc-acfe-4d16-b054-b415ad53c9ea` · Stage: Design · Implements [spec.md](spec.md) for
[intent.md](intent.md).

## Files, in order (package `carddemo.cbact04c`)

1. `modernized/cbact04c/pom.xml`: Java 21, JUnit Jupiter 5.x (test), Surefire 3.x. The jar manifest's
   Main-Class is `Cbact04c`. No other dependencies.
2. `src/main/java/.../Zoned.java`: overpunch decode/encode, given digits and scale, with modulo truncation.
3. `src/main/java/.../RecordFile.java`: reads fixed-width lines (strips CR, pads to LRECL) and writes them with LF.
4. `src/main/java/.../Records.java`: field offsets from the four copybooks, plus TRAN-RECORD assembly.
5. `src/main/java/.../Cbact04c.java`: CLI args, rules 1–8 from the spec, SYSOUT to a `PrintStream`, and `Abend`
   mapped to exit 16. The core is `run(Inputs, parm, now, out)`, so tests call it in-process.
6. `src/test/java/.../ZonedTest.java`, `RecordIoTest.java`: AC 8.
7. `src/test/java/.../GoldenTest.java`: AC 2, 3. Reads `../../legacy/golden` and `../../app/data/ASCII`.
8. `src/test/java/.../CharacterizationTest.java`, `AbendTest.java`: AC 4–7, D1/D2/D3, plus the synthetic cases
   from the spec's edge-case table.
9. `legacy/tests/cbact04c-synthetic.sh`: builds synthetic inputs (negative balance, a non-DEFAULT group hit,
   2 non-zero categories in one account, missing xref) and runs `INPUT_DIR=… legacy/harness/run.sh CBACT04C`.
   It then runs the Java jar on the same inputs and diffs all outputs. This proves R1 against real COBOL,
   not my reading of it.
10. `modernized/cbact04c/README.md`: how to run, and the preserved-defect list (pointer to the spec).

## Test strategy

- **Equivalence:** golden scenarios `CBACT04C` and `CBACT04C-after-CBTRN02C`. TRANSACT, ACCTFILE, SYSOUT and RC
  must match byte for byte, with `--parm 2022071800 --now 2022071800000000`.
- **Characterization:** pins D1 (acct 50 unchanged, 18.77 charged), D2 (an amount where truncate ≠ round),
  D3 (fallback), rate 0 → no tran, and the abend paths.
- **COBOL cross-check:** the synthetic script in step 9. Its expected values come from running COBOL, never
  from hand calculation.

Commands:

```sh
cd modernized/cbact04c && mvn -q verify
legacy/tests/cbact04c-synthetic.sh            # exit 0 = Java == COBOL on synthetic data
legacy/harness/golden.sh --check              # harness still green (untouched)
```

## Risks

| Risk | Mitigation |
|---|---|
| Sign of zero/negatives differs from GnuCOBOL (`{` vs `}`) | The synthetic COBOL run includes negative and −0 results, and is diffed. |
| BigDecimal division rounds before truncating | Use an exact multiply, then `divide(1200, 2, DOWN)`. A unit test covers the 28 golden amounts where rounding differs. |
| AIX duplicate order (D9) unknown in BDB | Add a duplicate-acct xref to the synthetic run and adopt whatever COBOL does. |
| Abend leaves VSAM partially updated; Java writes nothing | This is a documented deviation (spec rule 8). **Human decides** whether partial-write parity matters. |
| Golden paths are relative to the module | Resolve from `${project.basedir}/../..` via a Surefire system property. |

## Effort estimate

Build about 20 min, tests and synthetic cross-check about 15 min: **about 35 min** in total.
