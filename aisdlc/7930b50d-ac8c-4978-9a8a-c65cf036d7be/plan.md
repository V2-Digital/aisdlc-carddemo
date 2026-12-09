# CR-1 Plan — `CBACT04C` in Java 21

Implements [spec.md](spec.md). No changes to `app/`, `legacy/golden/`, `legacy/harness/` or `.github/`.

## Files (in order)

1. `modernized/cbact04c/pom.xml`: Java 21, JUnit Jupiter 5 (test scope), Surefire, a jar with `Main-Class`.
   Tests locate the repo root from `${project.basedir}/../..`.
2. `src/main/java/carddemo/cbact04c/Zoned.java`: overpunch decode/encode and fixed-size truncation.
3. `.../Records.java`: field offsets (spec table), the TRANSACT record builder, and the account rewrite.
4. `.../Cbact04c.java`: rules 1–9. Takes the PARM, the input/output dirs, a `Clock` and a SYSOUT sink, and returns the RC.
   An `AbendException` → RC 16.
5. `.../Main.java`: CLI wrapper (argument parsing, `--now`, `System.exit(rc)`).
6. Tests in `src/test/java/carddemo/cbact04c/`: `ZonedTest`, `InterestTest`, `GoldenEquivalenceTest`,
   `DefectR1Test`, `CharacterizationTest`, `AbendTest` (as listed in spec, Acceptance tests). Small synthetic inputs go under `@TempDir`.
7. `modernized/cbact04c/README.md`: how to run it, plus a list of the preserved defects.

## Test strategy

- Equivalence: golden scenarios `CBACT04C` and `CBACT04C-after-CBTRN02C`, compared byte for byte
  (TRANSACT, ACCTFILE, SYSOUT, RC) with the clock frozen at `2022071800000000`.
- Characterization and abend paths use synthetic inputs built from golden records (spec AC 5–8).
- A new COBOL test is not needed: the golden data already covers the legacy side, and the abend paths are pinned in Java.
- An optional cross-check feeds the same synthetic input to `INPUT_DIR=<dir> legacy/harness/run.sh CBACT04C <out>`
  for the zero-rate and negative-balance cases, to confirm the Java matches COBOL on them too (not committed as golden).

Commands:
```sh
cd modernized/cbact04c && mvn -q verify
legacy/harness/golden.sh --check
git diff --stat baseline -- legacy/golden legacy/harness .github   # must be empty
```

## Risks

| Risk | Mitigation |
|---|---|
| Truncation semantics (toward zero, high-order) differ from GnuCOBOL | Exact BigDecimal + `DOWN`. Pinned by 50 golden amounts + a negative case cross-checked on the harness. |
| Overpunch encoding of zero/negative (`{` vs `}`) | `ZonedTest` round-trips every golden numeric field. |
| SYSOUT byte detail (trailing spaces, status text) | Golden SYSOUT diff on both scenarios. Abend messages taken from code. |
| Line endings and padding (CRLF tcatbal, 36-byte xref) | Normalise on read, as `run.sh` does. Covered by the stock scenario. |
| Duplicate xref per account (R6) is unproven | Documented assumption + unit test of "first in file order". |

**Estimated effort:** build ~12 min, tests + golden verification ~10 min, total ~25 min.
