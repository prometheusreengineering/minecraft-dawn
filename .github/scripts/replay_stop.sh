#!/usr/bin/env bash
# Stops the replay .github/scripts/replay_start.sh started and lists what it couldn't answer, in the job summary when
# there is one. Run from the repository root.
set -euo pipefail

if [ -f replay/serve.pid ]; then
  kill "$(cat replay/serve.pid)" 2>/dev/null || true
  rm -f replay/serve.pid
fi

summary="${GITHUB_STEP_SUMMARY:-/dev/stdout}"
{
  echo "### Requests the Dawn recording couldn't answer"
  if [ -s replay/unanswered.txt ]; then
    echo '```'
    cat replay/unanswered.txt
    echo '```'
  else
    echo "None."
  fi
} >> "$summary"
