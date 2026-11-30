# CR-1 Review: `CBACT04C` → Java 21

**Verdict: ready to merge.** Both golden scenarios are byte-identical, all ten ACs are covered, and the judge dirs are untouched. The findings below are should-fix/nit only, with no blockers.

## What I ran

| Check | Result |
|---|---|
| `git diff baseline --stat -- legacy .github` | empty (golden, harness and CI untouched) |
| `mvn -q verify` in `modernized/cbact04c` | pass, **25 tests**, 0 failures |
| `GoldenEquivalenceTest` | byte-compares TRANSACT, ACCTFILE, SYSOUT and RC against the `legacy/golden/*` files themselves, not regenerated copies |
| **Independent cross-check** (my own data, not in the repo): acct 1 curr-bal `9999999999.99` with cat bal `999999999.99`; acct 2 cat bal `−999.99`. Ran the COBOL harness (`INPUT_DIR`) and the Java jar (CLI, `DD_*` env) | TRANSACT, ACCTFILE and SYSOUT **identical**, both RC 0. Amounts `0124999999I` (12,499,999.99) and `0000000124R` (−12.49). The overflowed balance is `00124999999H` (curr-bal wrapped mod 10^10). This confirms D2 and D4 and the negative overpunch against real COBOL, not just against the spec. |

Spot-checked against `CBACT04C.cbl`:
- the control break and D1 (`:188-221`);
- the open, read and abend message texts, and `FILE STATUS IS: NNNN00nn` (`:234-323, :372-460, :635-647`);
- the `1050` field offsets (cols 13/79/91 = `CVACT01Y` CURR-BAL, CYC-CREDIT, CYC-DEBIT);
- the group-id offset 112 (col 113).

All of them match.

## Findings

1. **should-fix**: the D3 test checks arithmetic, not the program. `DefectTest.java:29-32` asserts `(999_999 + 1) % 1_000_000 == 0` and never runs `InterestCalc`, so it would still pass if `InterestCalc.java:144` were changed. Fix: add a package-private constructor or setter for the starting `suffix` and assert that a written TRAN-ID ends in `000000`.
2. **should-fix**: an abend leaves different files behind than legacy does. Java writes both outputs only at the end (`InterestCalc.java:111-112`), so after an abend nothing is written. Legacy REWRITEs each account in place as it goes and has already opened TRANSACT as OUTPUT. A mid-run abend there leaves earlier accounts updated and TRANSACT holding partial records. Java's behaviour is arguably safer, but it changes what happens on restart. Fix: document it in `spec.md` and the README as an intended divergence, or a human accepts it (see below).
3. **should-fix**: rewriting ACCTFILE in place is not atomic. By default `DD_ACCTFILE_OUT` is unset (`Main.java:30-33`) and `Files.writeString` truncates the master before writing it. A crash part-way through the write corrupts the account master. Fix: in `Datasets.write`, write to `file + ".tmp"` and then `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`.
4. **nit**: bad numeric data fails differently. `Zoned.decode` throws `IllegalArgumentException` on a non-numeric field (`Zoned.java:28`), which gives a stack trace and exit 1, not RC 16. This is out of scope for like-for-like, but worth noting for operations. The same applies to a malformed `CARDDEMO_CURRENT_DATE` (`Main.java:55-60`).
5. **nit**: `AbendTest.missingXrefAbends` (`AbendTest.java:22`) does not assert the preceding `ACCOUNT NOT FOUND: 00000000009` line, which legacy prints at `:397`. Fix: use `endsWith` with the full 4-line block, as the account test does.
6. **nit**: `Fx.java:76` has a leftover expression, `Datasets.pad("", 0).length() +`, that always adds 0. Fix: use named offsets, e.g. `substring(132, 143)`.
7. **nit**: `Datasets.pad` (`Datasets.java:37-41`) silently truncates input lines longer than LRECL. That is acceptable, but a one-line comment would make it clear it's intentional.
8. **nit**: the README links `aisdlc/<run>/spec.md` as a placeholder (`README.md:3`). Fix: put the real run path in.
9. **nit**: `DD_ACCTFILE_OUT` is an addition that is not in `spec.md`. It's harmless and documented in the README, so add one line to the spec.

## What a human should look at before merging

- **Decide on finding 2**: whether to accept "no partial outputs on abend" as a documented divergence from legacy restart semantics. Ops runbooks that assume VSAM-style partial updates would need to change.
- **Defects D1–D7 are preserved deliberately**, D1 in particular: account `00000000050` is charged 18.77 but its balance never moves. Each one needs a separate fix decision (a new CR). The characterization tests will fail on purpose when they're fixed.
- **D6 divergence**: a short PARM is padded with spaces in Java, while the mainframe produces garbage. This can't be compared against the harness.
- Production should set `CARDDEMO_CURRENT_DATE` only for reproducible runs. If it's unset, the clock is system **UTC**, which may differ from the mainframe's local time in the timestamps.
