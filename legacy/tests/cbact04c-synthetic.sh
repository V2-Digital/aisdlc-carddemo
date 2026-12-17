#!/usr/bin/env bash
# Java CBACT04C vs the real COBOL on synthetic inputs (negative balance, group hit,
# 2 non-zero categories, zero rate, last-account defect, abends).
# Run from the repo root. Exit non-zero on any difference.
set -uo pipefail
ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
cd "$ROOT"
FIX=legacy/tests/cbact04c-synthetic
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
(cd modernized/cbact04c && mvn -q -DskipTests package) || { echo "FAIL: mvn package"; exit 1; }
JAR=$ROOT/modernized/cbact04c/target/cbact04c.jar
fail=0
for sc in ok missing-xref missing-account missing-default; do
  mkdir -p "$W/$sc/cobol" "$W/$sc/java"
  INPUT_DIR="$ROOT/$FIX/$sc" legacy/harness/run.sh CBACT04C "$W/$sc/cobol" >/dev/null 2>&1
  crc=$(cat "$W/$sc/cobol/RC.txt")
  d="$ROOT/$FIX/$sc"
  java -jar "$JAR" --parm 2022071800 --now 2022071800000000 \
    --dd TCATBALF="$d/TCATBALF.txt" --dd XREFFILE="$d/XREFFILE.txt" \
    --dd ACCTFILE="$d/ACCTFILE.txt:$W/$sc/java/ACCTFILE.txt" --dd DISCGRP="$d/DISCGRP.txt" \
    --dd TRANSACT="$W/$sc/java/TRANSACT.txt" >"$W/$sc/java/SYSOUT.txt" 2>/dev/null
  jrc=$?
  [[ $crc == "$jrc" ]] || { echo "FAIL $sc: rc cobol=$crc java=$jrc"; fail=1; }
  # SYSOUT: compare ignoring the COBOL-only trailing nothing; both are DISPLAY lines
  cmp -s "$W/$sc/cobol/SYSOUT.txt" "$W/$sc/java/SYSOUT.txt" || { echo "FAIL $sc: SYSOUT differs"; diff "$W/$sc/cobol/SYSOUT.txt" "$W/$sc/java/SYSOUT.txt" | head; fail=1; }
  if [[ $sc == ok ]]; then
    for f in TRANSACT ACCTFILE; do
      cmp -s "$W/$sc/cobol/$f.txt" "$W/$sc/java/$f.txt" || { echo "FAIL $sc: $f differs"; fail=1; }
    done
    [[ $(wc -l <"$W/$sc/java/TRANSACT.txt") -gt 0 ]] || { echo "FAIL: no transactions"; fail=1; }
  else
    [[ $jrc == 16 ]] || { echo "FAIL $sc: expected abend rc 16, got $jrc"; fail=1; }
    [[ ! -e "$W/$sc/java/TRANSACT.txt" ]] || { echo "FAIL $sc: java wrote output on abend"; fail=1; }
  fi
  echo "$sc: cobol rc=$crc java rc=$jrc"
done
exit $fail
