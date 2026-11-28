#!/usr/bin/env bash
# Runs the collector every INTERVAL minutes for up to MAX_MINUTES, publishing the
# feed to the `data` branch after each pass. The workflow re-dispatches itself
# when a loop ends (GitHub's cron is unreliable for new repositories).
set -u
INTERVAL=${INTERVAL:-20}
MAX_MINUTES=${MAX_MINUTES:-330}
FORCE=${FORCE:-false}
START=$(date +%s)
REPO_URL="https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}.git"

mkdir -p /tmp/prev
if git fetch -q --depth=1 origin data 2>/dev/null; then
  git show origin/data:state.json > /tmp/prev/state.json 2>/dev/null || rm -f /tmp/prev/state.json
fi

pass=0
while :; do
  pass=$((pass+1))
  T0=$(date +%s)
  echo "::group::pass $pass $(date -u +%H:%M)"
  git pull -q --ff-only origin main || true          # picks up admin edits and source changes
  pip install -q -r collector/requirements.txt >/dev/null 2>&1 || true
  rm -rf /tmp/feed
  ARGS="--out /tmp/feed"
  [ -f /tmp/prev/state.json ] && ARGS="$ARGS --state /tmp/prev/state.json"
  if [ "$FORCE" = "true" ] && [ $pass -eq 1 ]; then ARGS="$ARGS --force"; fi
  if (cd collector && python -m dpi.main $ARGS); then
    cp /tmp/feed/state.json /tmp/prev/state.json
    (
      cd /tmp/feed
      printf '# Damascus Property Intelligence — public feed\nGenerated automatically. Do not edit.\n' > README.md
      git init -q -b data
      git config user.name "dpi-collector"
      git config user.email "actions@users.noreply.github.com"
      git add -A && git commit -q -m "Feed $(date -u +%Y-%m-%dT%H:%MZ)"
      git push -q --force "$REPO_URL" data:data && echo "published $(python3 -c 'import json;print(json.load(open("meta.json"))["count"])') properties"
      for f in meta.json properties.json market.json; do curl -s -m 20 "https://purge.jsdelivr.net/gh/${GITHUB_REPOSITORY}@data/$f" > /dev/null || true; done
    )
  else
    echo "collector pass failed; keeping previous feed"
  fi
  echo "::endgroup::"
  ELAPSED=$(( ($(date +%s) - START) / 60 ))
  if [ "${LOOP:-true}" != "true" ] || [ $((ELAPSED + INTERVAL)) -ge "$MAX_MINUTES" ]; then break; fi
  SLEEP=$(( INTERVAL*60 - ($(date +%s) - T0) ))
  [ $SLEEP -gt 0 ] && sleep $SLEEP
done
echo "loop finished after $pass passes"
