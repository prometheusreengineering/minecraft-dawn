#!/usr/bin/env bash
# Gathers what a Verity job's games left for the coverage job and pr-report.yml into <out>: Verity's junit.xml from
# <report dir> (one test suite per target), and the JaCoCo agent's game.exec and dumped classes from coverage/
# (verity_profile.sh). Warns about what's missing; never fails, so the upload after it always runs. Each game in
# TARGETS (comma separated, the job's matrix.targets) without a result, because the job failed before it ran, gets a
# failing one (pr_report.py missing-games), so it counts as failed rather than dropping out of the count. With a label, each
# target's test suite is named "<target> <label>", so the live job's game ("live") gets its own row next to the
# signed-in game of the same version in the Tests and Games checks.
#   collect_games.sh <report dir> <out> [label]
set -uo pipefail
report="${1:-}"
out="$2"
label="${3:-}"
mkdir -p "$out"
# Verity gives Windows paths on Windows (D:\a\...)
report="$(cygpath -u "$report" 2>/dev/null || echo "$report")"
if [ -n "$report" ] && [ -f "$report/junit.xml" ]; then
  if [ -n "$label" ]; then
    sed "s/<testsuite name=\"\([^\"]*\)\"/<testsuite name=\"\1 $label\"/" "$report/junit.xml" > "$out/junit.xml"
  else
    cp "$report/junit.xml" "$out/"
  fi
else
  echo "::warning::Verity wrote no junit.xml"
fi
if [ -n "${TARGETS:-}" ]; then
  py=python3; [ "${RUNNER_OS:-}" = Windows ] && py=python
  "$py" -I "$PROMETHEUS_CI/pr_report.py" missing-games --junit "$out/junit.xml" --games "$TARGETS" ${label:+--label "$label"} || true
fi
if [ -f coverage/game.exec ]; then cp coverage/game.exec "$out/"; else echo "::warning::No game wrote coverage data"; fi
if [ -d coverage/classes ]; then cp -r coverage/classes "$out/"; fi
exit 0
