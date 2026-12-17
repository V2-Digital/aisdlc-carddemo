# Build notes — CR-1

Implemented `modernized/cbact04c/` (`Zoned`, `RecordFile`, `Records`, `Cbact04c`, pom, README).

**Evidence:** the jar run on both golden scenarios gives TRANSACT, ACCTFILE and SYSOUT byte-identical to
`legacy/golden/CBACT04C` and `CBACT04C-after-CBTRN02C`. Exit 0 on both.

**Spec correction:** the spec's offsets for the cycle credit, cycle debit and group id were 2 bytes too low.
The copybook-derived offsets are credit 78, debit 90, group 112 (ACCT-ADDR-ZIP is 102). The code uses these.

**Not done (Test stage):** JUnit tests, `legacy/tests/cbact04c-synthetic.sh`.
**Env note:** `mvn -o` does not work, because `~/.m2` is empty. Use online `mvn`.
