# CR-1 Plan: `CBACT04C` → `modernized/cbact04c/`

The behaviour is defined in [spec.md](spec.md). Package `com.carddemo.cbact04c`, with no frameworks.

## Files, in build order

1. `modernized/cbact04c/pom.xml`: Java 21 (`maven.compiler.release`), `junit-jupiter` (test scope), and `maven-surefire-plugin`. The jar manifest points `Main-Class` at `Cbact04c`.
2. `src/main/java/.../Zoned.java`: overpunch decode and encode, with truncation of `(digits, scale)` mod 10^n.
3. `src/main/java/.../RecordIo.java`: reads lines (strips `\r`, pads to LRECL) and writes them with LF endings.
4. `src/main/java/.../Cbact04c.java`: the `run(parm, inDir, outDir, Clock, PrintStream sysout)` logic for spec rules 1-8. It returns the RC. `main` parses the arguments and `CARDDEMO_CURRENT_DATE`, then calls `System.exit(rc)`.
5. `src/test/java/.../ZonedTest.java`, `InterestTest.java`, `GoldenEquivalenceTest.java`, `AbendTest.java` and `DefectTest.java`. The spec maps each test to its AC.
6. `modernized/cbact04c/README.md`: about 10 lines covering how to build and run, the CLI, and the env var.

No changes to `app/`, `legacy/` or `.github/`. No new COBOL tests: the existing golden files already pin the legacy behaviour.

## Test strategy

**Equivalence.** The golden scenarios are:

- `legacy/golden/CBACT04C/`, with stock inputs from `app/data/ASCII/`
- `legacy/golden/CBACT04C-after-CBTRN02C/`, with `ACCTFILE` and `TCATBALF` taken from `legacy/golden/CBTRN02C/`

For each scenario, `GoldenEquivalenceTest`:

- copies the inputs into a `@TempDir`;
- runs with PARM `2022071800` and the fixed clock `2022-07-18T00:00:00Z`;
- runs `assertArrayEquals` on the bytes of `TRANSACT`, `ACCTFILE`, `SYSOUT` and `RC`.

**Unit and characterization tests** run on small synthetic inputs written by the tests themselves: abends, R1-R5, negatives and overflow.

**Commands:**

```
mvn -q -f modernized/cbact04c test
mvn -q -f modernized/cbact04c package
CARDDEMO_CURRENT_DATE=2022071800000000 java -jar modernized/cbact04c/target/cbact04c-*.jar 2022071800 <in> /tmp/out
diff -r /tmp/out legacy/golden/CBACT04C          # CLI cross-check
legacy/harness/golden.sh --check                 # confirms the legacy side is untouched
```

## Top risks

| Risk | Mitigation |
|---|---|
| SYSOUT byte drift (trailing spaces, the TCATBAL DISPLAY of a 50-byte record) | The golden byte-compare of SYSOUT catches any drift |
| Stock input DD names differ from the harness DD files (`tcatbal.txt` vs `TCATBALF.txt`) | The test maps the file names explicitly; the mapping is documented in the README |
| `BigDecimal` truncation or sign mistakes (−0, mod 10^n) | `RoundingMode.DOWN`, then `remainder(10^n)`; unit tests cover the edges |
| Mixed CRLF in `tcatbal.txt` and 36-byte xref lines | `RecordIo` normalises them, with a dedicated test |
| Timestamp hundredths and time zone | The clock is injected in UTC and formatted from the `Clock` only |

## Estimate

Build: about 15 min. Tests and golden proof: about 10 min. **Total: about 25 min.**
