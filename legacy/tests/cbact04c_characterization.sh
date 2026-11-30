#!/usr/bin/env bash
# Characterization of COBOL CBACT04C edge cases that the Java rewrite (CR-1) must match.
# Fixtures: legacy/tests/cbact04c_characterization/{neg,noxref,nodefault}. Run from repo root.
set -uo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
FIX=legacy/tests/cbact04c_characterization
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
fail=0
check() { if [[ $2 == "$3" ]]; then echo "ok   $1"; else echo "FAIL $1: expected [$3] got [$2]"; fail=1; fi; }
run() { INPUT_DIR=$FIX/$1 legacy/harness/run.sh CBACT04C "$W/$1" >/dev/null 2>&1; }

# neg: balance -1000.05 truncates toward zero (-12.50); acct 1 += -12.50; acct 3 (last) untouched
run neg
check "neg rc" "$(cat "$W/neg/RC.txt")" 0
check "neg amount" "$(cut -c133-143 "$W/neg/TRANSACT.txt" | head -1)" "0000000125}"
check "neg zero amount is +0" "$(cut -c133-143 "$W/neg/TRANSACT.txt" | sed -n 2p)" "0000000000{"
check "neg acct1 balance" "$(cut -c13-24 "$W/neg/ACCTFILE.txt" | head -1)" "00000001815{"

# noxref / nodefault: abend RC 16, exact SYSOUT tail (run.sh does not export outputs on abend)
INPUT_DIR=$FIX/noxref legacy/harness/run.sh CBACT04C "$W/noxref" >/dev/null 2>&1; rc=$?
check "noxref rc" "$rc" 16
check "noxref sysout" "$(tail -4 "$W/noxref/SYSOUT.txt" | tr '\n' '|')" \
  "ACCOUNT NOT FOUND: 00000000001|ERROR READING XREF FILE|FILE STATUS IS: NNNN0023|ABENDING PROGRAM|"
INPUT_DIR=$FIX/nodefault legacy/harness/run.sh CBACT04C "$W/nodefault" >/dev/null 2>&1; rc=$?
check "nodefault rc" "$rc" 16
check "nodefault sysout" "$(tail -5 "$W/nodefault/SYSOUT.txt" | tr '\n' '|')" \
  "DISCLOSURE GROUP RECORD MISSING|TRY WITH DEFAULT GROUP CODE|ERROR READING DEFAULT DISCLOSURE GROUP|FILE STATUS IS: NNNN0023|ABENDING PROGRAM|"
exit $fail
